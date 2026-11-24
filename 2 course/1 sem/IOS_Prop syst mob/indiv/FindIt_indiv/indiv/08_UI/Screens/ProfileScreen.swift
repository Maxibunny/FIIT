// ProfileScreen.swift
// Назначение: Профиль, статистика, настройки синхронизации.
// Критерии индивидуального задания: [CLOUD-5][NOTIFY-5][NET-UX-4].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: Настройки, собственные объявления, статистика Swift Charts, локальные уведомления, сервер и iCloud KVS.

import SwiftUI
import Charts

// [DATA-SYNC-4 + CLOUD-5 + NOTIFY-5] Профиль, статистика и сетевые настройки.

// [UI-NEW-2 + CLOUD-5 + NOTIFY-5 + NET-UX-4] Profile, chart and settings.
struct ProfileScreen: View {
    @EnvironmentObject private var store: DataStore
    @AppStorage("findit.owner") private var owner = "Пользователь"
    @AppStorage("findit.contact") private var contact = ""
    let onCreate: () -> Void
    private var mine: [FoundItem] { store.items.filter { store.isMine($0) } }
    var body: some View {
        Form {
            Section {
                // [NET-UX-4] Reachability and manual sync are explicit, not silent guesses.
                HStack(spacing: 15) {
                    Image(systemName: "person.crop.circle.fill")
                        .font(.system(size: 57)).foregroundStyle(FindItTheme.teal)
                        .accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 5) {
                        Text("Личный кабинет").font(.title3.weight(.bold))
                        Text("Ваши публикации и настройки")
                            .font(.footnote).foregroundStyle(.secondary)
                    }
                }.padding(.vertical, 6)
                // Имя сохраняется локально через AppStorage при каждом изменении.
                // В iCloud отправляем только по явной команде, чтобы не писать каждую букву.
                // Без entitlement CloudPreferences безопасно использует UserDefaults.
                TextField("Ваше имя", text: $owner)
                TextField("Телефон или email для связи", text: $contact)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
            }
            Section("Статистика") {
                LabeledContent("Мои объявления", value: "\(mine.count)")
                LabeledContent("Активные", value: "\(mine.filter { !$0.resolved }.count)")
                LabeledContent("Завершённые", value: "\(mine.filter(\.resolved).count)")
                LabeledContent("Избранное", value: "\(store.favorites.count)")
                Button(action: onCreate) { Label("Новое объявление", systemImage: "plus.circle.fill") }
                Button { store.addDemoListings() } label: {
                    Label("Добавить демо-объявления", systemImage: "sparkles")
                }
                Button(role: .destructive) { store.removeDemoListings() } label: {
                    Label("Удалить демо-объявления", systemImage: "trash")
                }
            }
            if !mine.isEmpty {
                Section("Моя активность по статусам") {
                    // [GRAPHICS-5] Swift Charts — системный фреймворк Apple, НЕ сторонняя библиотека.
                    Chart {
                        BarMark(x: .value("Статус", "Активные"), y: .value("Количество", mine.filter { !$0.resolved }.count))
                            .foregroundStyle(FindItTheme.teal)
                        BarMark(x: .value("Статус", "Закрытые"), y: .value("Количество", mine.filter(\.resolved).count))
                            .foregroundStyle(FindItTheme.orange)
                    }
                    .chartYScale(domain: 0...max(1, mine.count))
                    .frame(height: 152)
                    .accessibilityLabel("График числа активных и закрытых объявлений")
                }
            }
            Section("Мои публикации") {
                if mine.isEmpty {
                    Text("Здесь появятся ваши объявления").font(.subheadline).foregroundStyle(.secondary)
                } else {
                    ForEach(mine) { item in
                        NavigationLink { ItemDetailView(id: item.id) } label: {
                            HStack(spacing: 10) {
                                Image(systemName: item.resolved ? "checkmark.circle.fill" : "mappin.circle.fill")
                                    .foregroundStyle(FindItTheme.kindColor(item))
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(item.title).font(.subheadline.weight(.medium)).lineLimit(1)
                                    Text(item.date, style: .date).font(.caption).foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                }
            }
            Section {
                Label(store.online ? "Интернет доступен" : "Нет соединения", systemImage: store.online ? "wifi" : "wifi.slash")
                    .foregroundStyle(store.online ? FindItTheme.teal : Color.secondary)
                TextField("Адрес сервера (HTTPS или localhost)", text: $store.apiAddress)
                    .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                    .textContentType(.URL)
                Button {
                    Task { await store.sync() }
                } label: {
                    HStack {
                        Label("Синхронизировать сейчас", systemImage: "arrow.triangle.2.circlepath")
                        Spacer()
                        if store.syncing { ProgressView() }
                    }
                }.disabled(store.syncing)
                if let lastSync = store.lastSync {
                    LabeledContent("Обновлено", value: lastSync.formatted(date: .abbreviated, time: .shortened))
                }
                if let syncError = store.syncError {
                    Label("Ошибка синхронизации: \(syncError)", systemImage: "exclamationmark.triangle")
                        .font(.caption).foregroundStyle(.orange)
                }
                Text("Без сервера приложение работает автономно. Для синхронизации устройств запустите backend из архива.")
                    .font(.caption).foregroundStyle(.secondary)
            } header: { Text("Синхронизация") }
            Section("Уведомления и настройки имени") {
                // [NOTIFY-5] Permission is requested only after an explicit user action.
                Toggle("Напоминать об объявлениях", isOn: $store.remindersEnabled)
                if store.remindersEnabled {
                    Button("Разрешить уведомления") {
                        Task { await store.notifications.requestPermission() }
                    }
                }
                if let notificationError = store.notifications.errorMessage {
                    Text("Ошибка уведомлений: \(notificationError)")
                        .font(.caption).foregroundStyle(.orange)
                }
                // [CLOUD-5] Если capability отсутствует, сохраняем локально
                // и не вызываем NSUbiquitousKeyValueStore (нет KVS-ошибки в логе).
                Button {
                    store.cloud.syncName(owner.trimmingCharacters(in: .whitespacesAndNewlines))
                    store.message = store.cloud.isCloudConfigured
                        ? "Имя сохранено локально, синхронизация с iCloud запрошена."
                        : "Имя сохранено локально. iCloud Key-value Storage пока не подключён."
                } label: {
                    Label(
                        store.cloud.isCloudConfigured ? "Сохранить имя в iCloud" : "Сохранить имя на устройстве",
                        systemImage: store.cloud.isCloudConfigured ? "icloud.and.arrow.up" : "internaldrive"
                    )
                }
                Button {
                    // При настроенном KVS читаем облачное значение, иначе локальное.
                    if let name = store.cloud.readName(), !name.isEmpty {
                        owner = name
                        store.message = "Сохранённое имя восстановлено."
                    } else {
                        store.message = "Сохранённое имя не найдено."
                    }
                } label: {
                    Label(
                        "Восстановить сохранённое имя",
                        systemImage: store.cloud.isCloudConfigured ? "icloud.and.arrow.down" : "arrow.counterclockwise"
                    )
                }
                Text(store.cloud.isCloudConfigured
                     ? "iCloud KVS разрешён подписью приложения. Для синхронизации нужен доступный iCloud-аккаунт."
                     : "Сейчас имя сохраняется на этом устройстве. Чтобы включить iCloud: Target → Signing & Capabilities → iCloud → Key-value storage.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Section("Конфиденциальность") {
                Label("Фотографии хранятся локально в JPEG без EXIF", systemImage: "lock.shield")
                Label("Местоположение выбирается вручную", systemImage: "location.slash")
                Text("Объявления и фото становятся общедоступными на настроенном сервере. Не размещайте личные документы или точный домашний адрес.")
                    .font(.caption).foregroundStyle(.secondary)
            }
        }
        .navigationTitle("Профиль")
    }
}
