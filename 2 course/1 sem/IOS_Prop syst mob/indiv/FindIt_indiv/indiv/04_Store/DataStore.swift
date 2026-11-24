// DataStore.swift
// Назначение: Единое состояние приложения и операции с объявлениями.
// Критерии индивидуального задания: [DATA-SYNC-4][NET-UX-4][DATA-CORE-4].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: ContentView создаёт DataStore → экраны читают @Published items → save/delete → Core Data → sync → ItemAPI.

import Foundation
import SwiftUI
import Combine
import UIKit

// [DATA-SYNC-4] Single source of truth for screens: Core Data cache + remote sync queue.
@MainActor final class DataStore: ObservableObject {
    @Published private(set) var items: [FoundItem] = []
    @Published var message: String?
    @Published private(set) var ready = false
    @Published private(set) var loadError: String? // [DATA-CORE-4] Видимый сбой открытия базы.
    @Published private(set) var online = false
    @Published private(set) var syncing = false
    @Published private(set) var lastSync: Date?
    @Published private(set) var syncError: String?
    @Published private(set) var favorites: Set<UUID> = []
    @Published var apiAddress: String {
        didSet { UserDefaults.standard.set(apiAddress.trimmingCharacters(in: .whitespacesAndNewlines), forKey: "findit.api.address") }
    }
    @Published var remindersEnabled = UserDefaults.standard.bool(forKey: "findit.reminders") {
        didSet {
            UserDefaults.standard.set(remindersEnabled, forKey: "findit.reminders")
            // [NOTIFY-5] Newly enabling reminders schedules EXISTING active listings.
            Task {
                if remindersEnabled {
                    await notifications.requestPermission()
                    // [NOTIFY-5] Если разрешение отклонено или переключатель уже выключен,
                    // не ставим уведомления в очередь.
                    guard remindersEnabled, notifications.allowed else {
                        if remindersEnabled { remindersEnabled = false }
                        return
                    }
                    for item in items where isMine(item) && !item.resolved {
                        guard remindersEnabled else { break }
                        await notifications.scheduleReminder(for: item)
                    }
                } else {
                    for item in items where isMine(item) { notifications.cancel(item.id) }
                }
            }
        }
    }

    let location = LocationService()
    let notifications = NotificationService()
    let cloud = CloudPreferences()
    private let persistence = ItemCoreDataStore()
    private let photos = ItemImageStore()
    private let favoriteStorage = FavoritesStore()
    private let network = NetworkMonitor()
    private var subscriptions: Set<AnyCancellable> = []
    private var syncAgain = false // Changed during an awaited request? Repeat after current pass.
    private let deletedKey = "findit.deleted.ids" // compatible with v3
    private var deletedIDs: Set<UUID> {
        get { Set((UserDefaults.standard.stringArray(forKey: deletedKey) ?? []).compactMap(UUID.init(uuidString:))) }
        set { UserDefaults.standard.set(newValue.map(\.uuidString), forKey: deletedKey) }
    }
    let ownerID: String
    private let deviceToken: String

    init() {
        apiAddress = UserDefaults.standard.string(forKey: "findit.api.address") ?? ""
        ownerID = DeviceIdentity.id
        deviceToken = DeviceIdentity.token
        favorites = favoriteStorage.ids
        network.$isConnected.receive(on: DispatchQueue.main).sink { [weak self] connected in
            self?.online = connected
        }.store(in: &subscriptions)
        persistence.onSave = { [weak self] in self?.reload() }
        Task {
            do {
                try await persistence.open()
                ready = true
                reload()
                migrateLegacyOwnership()
            } catch {
                loadError = "Ошибка локальной базы данных: \(error.localizedDescription)"
                message = loadError
            }
        }
    }

    // [DATA-SYNC-4] Narrow v3 migration: do not claim arbitrary records with a matching name.
    private func migrateLegacyOwnership() {
        let owner = UserDefaults.standard.string(forKey: "findit.owner") ?? "Пользователь"
        for item in items where item.ownerID == "local-user" && item.owner == owner {
            var migrated = item
            migrated.ownerID = ownerID
            migrated.dirty = true
            do { try persistence.upsert(migrated) }
            catch { message = "Не удалось обновить владельца старого объявления: \(error.localizedDescription)" }
        }
        reload()
    }

    func reload() {
        guard ready else { return }
        do { items = try persistence.all() }
        catch { message = "Не удалось прочитать объявления: \(error.localizedDescription)" }
    }
    func isMine(_ item: FoundItem) -> Bool { item.ownerID == ownerID }
    func toggleFavorite(_ id: UUID) {
        favoriteStorage.toggle(id)
        favorites = favoriteStorage.ids
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
    }
    @discardableResult func save(_ entry: FoundItem) -> Bool {
        // [DATA-SYNC-4] Commit locally FIRST; server failure must not lose user's edit.
        var item = entry
        if let prior = items.first(where: { $0.id == item.id }), !isMine(prior) {
            message = "Редактировать можно только свои объявления."; return false
        }
        item.title = item.title.trimmingCharacters(in: .whitespacesAndNewlines)
        item.note = item.note.trimmingCharacters(in: .whitespacesAndNewlines)
        item.updatedAt = Date()
        item.dirty = true
        if item.ownerID == nil || item.ownerID == "local-user" { item.ownerID = ownerID }
        do {
            try persistence.upsert(item)
            reload()
            if syncing { syncAgain = true }
            UINotificationFeedbackGenerator().notificationOccurred(.success)
            if remindersEnabled && !item.resolved { Task { await notifications.scheduleReminder(for: item) } }
            if item.resolved { notifications.cancel(item.id) }
            if online && !apiAddress.isEmpty { Task { await sync(silent: true) } }
            return true
        } catch { message = error.localizedDescription; return false }
    }
    func delete(_ item: FoundItem) -> Bool {
        // [DATA-SYNC-4] Deletion queue survives offline periods (except purely local demo records).
        guard isMine(item) else { message = "Удалять можно только свои объявления."; return false }
        do {
            try persistence.remove(item.id)
            if !item.isDemo {
                var deleted = deletedIDs; deleted.insert(item.id); deletedIDs = deleted
            }
            if syncing { syncAgain = true }
            favoriteStorage.discard(item.id); favorites = favoriteStorage.ids
            notifications.cancel(item.id)
            reload()
            if let image = item.photo { photos.removeIfUnused(image, items: items) }
            UINotificationFeedbackGenerator().notificationOccurred(.warning)
            if online && !apiAddress.isEmpty { Task { await sync(silent: true) } }
            return true
        } catch { message = error.localizedDescription; return false }
    }
    func photo(_ name: String?, thumbnail: Bool = true) -> UIImage? { photos.image(name, thumbnail: thumbnail) }
    func storePhoto(_ data: Data) -> String? {
        do { return try photos.store(data) }
        catch { message = error.localizedDescription; return nil }
    }
    func discardPhotoIfUnused(_ name: String) { photos.removeIfUnused(name, items: items) }


    // [UI-NEW-2] Training fixtures are clearly marked, local-only, and never uploaded.
    func addDemoListings() {
        guard ready else { return }
        guard !items.contains(where: \.isDemo) else { message = "Демо-объявления уже добавлены."; return }
        let examples: [(String, String, String, Double, Double)] = [
            ("Ключи с голубым брелоком", "Учебный пример. Потеряны возле сквера.", "Потеряно", 47.2304, 39.7149),
            ("Найден чёрный рюкзак", "Учебный пример. В рюкзаке спортивная форма.", "Найдено", 47.2230, 39.7292),
            ("Очки в сером футляре", "Учебный пример. Оставлены возле остановки.", "Потеряно", 47.2370, 39.7117),
            ("Перчатки зимние", "Учебный пример. Найдены у входа в парк.", "Найдено", 47.2250, 39.7390)
        ]
        for (index, example) in examples.enumerated() {
            var entry = FoundItem(title: example.0, note: example.1, kind: example.2,
                                  lat: example.3, lon: example.4, owner: "Демонстрация FindIt",
                                  date: Date().addingTimeInterval(Double(-index) * 3600), dirty: false,
                                  ownerID: ownerID, demo: true)
            entry.updatedAt = Date()
            do { try persistence.upsert(entry) }
            catch { message = error.localizedDescription; return }
        }
        reload()
    }
    func removeDemoListings() {
        guard ready else { return }
        for entry in items where entry.isDemo {
            do { try persistence.remove(entry.id) }
            catch { message = "Не удалось удалить демо-объявление: \(error.localizedDescription)"; return }
        }
        reload()
    }

    func sync(silent: Bool = false) async {
        if syncing { syncAgain = true; return }
        guard !apiAddress.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            if !silent { message = "Введите адрес сервера в профиле. Без него всё сохраняется локально." }
            return
        }
        guard online else { if !silent { message = "Нет подключения. Изменения останутся на устройстве." }; return }
        guard ready else { return }
        syncing = true
        defer {
            syncing = false
            if syncAgain {
                syncAgain = false
                Task { await sync(silent: true) }
            }
        }
        do {
            syncError = nil
            let api = try ItemAPI(address: apiAddress, ownerID: ownerID, deviceToken: deviceToken)
            defer { api.session.finishTasksAndInvalidate() }
            try await api.health()
            for id in deletedIDs.sorted(by: { $0.uuidString < $1.uuidString }) {
                try await api.delete(id)
                var ids = deletedIDs; ids.remove(id); deletedIDs = ids
            }
            // [DATA-SYNC-4] Apply server deletion tombstones before the next remote merge.
            let tombstones = try await api.fetchDeletedIDs()
            for id in tombstones {
                // Prefer the server's definitive deletion over any stale local snapshot.
                if let local = items.first(where: { $0.id == id }) {
                    try persistence.remove(id)
                    reload()
                    notifications.cancel(id)
                    favoriteStorage.discard(id)
                    favorites = favoriteStorage.ids
                    if let name = local.photo { photos.removeIfUnused(name, items: items) }
                }
                if deletedIDs.contains(id) {
                    var ids = deletedIDs; ids.remove(id); deletedIDs = ids
                }
            }
            // Snapshot the queue; a user may edit items while an awaited request is running.
            let pending = items.filter { $0.dirty && !$0.isDemo }
            for item in pending {
                // Never re-publish a record deleted while the current sync pass was awaiting I/O.
                guard items.contains(where: { $0.id == item.id }), !deletedIDs.contains(item.id) else { continue }
                // [MEDIA-LOCAL-4] Missing photo files must NOT be advertised as uploaded.
                let attachment: Data?
                if let name = item.photo {
                    guard let bytes = photos.data(name) else { throw SyncFailure.missingPhoto(item.title) }
                    attachment = bytes
                } else { attachment = nil }
                try await api.put(item)
                if let attachment {
                    try await api.uploadPhoto(attachment, id: item.id)
                }
                // Avoid marking an item clean if it was modified during upload.
                // [DATA-SYNC-4] Сравниваем всю модель, а не только Date: правка после
                // отправки HTTP не должна сбросить dirty-флаг более новой версии.
                if let current = items.first(where: { $0.id == item.id }), current == item {
                    var clean = current; clean.dirty = false
                    try persistence.upsert(clean)
                    reload()
                }
            }
            let remote = try await api.fetch()
            var mediaFailures = 0
            for entry in remote where entry.isValid && !deletedIDs.contains(entry.id) && !tombstones.contains(entry.id) {
                if let local = items.first(where: { $0.id == entry.id }), local.dirty { continue }
                var clean = entry
                clean.dirty = false
                // [DATA-CORE-4] Skip unchanged rows to avoid excessive SQLite writes.
                if items.first(where: { $0.id == clean.id }) != clean {
                    try persistence.upsert(clean)
                    reload()
                }
                if let name = clean.photo, !photos.contains(name) {
                    do { let data = try await api.downloadPhoto(id: clean.id); try photos.storeRemote(data, name: name); reload() }
                    catch {
                        mediaFailures += 1
                        NSLog("FindIt media unavailable for %@: %@", clean.id.uuidString, error.localizedDescription)
                    }
                }
            }
            lastSync = Date()
            syncError = mediaFailures == 0 ? nil : "Не загружено фото: \(mediaFailures). Повторите синхронизацию позже."
            if !silent { message = syncError ?? "Данные синхронизированы." }
        } catch {
            syncError = error.localizedDescription
            if !silent { message = "Не удалось синхронизировать: \(error.localizedDescription)" }
        }
    }
}

private enum SyncFailure: LocalizedError {
    case missingPhoto(String)
    var errorDescription: String? {
        switch self {
        case .missingPhoto(let title):
            return "Нет файла фотографии для «\(title)». Откройте объявление и замените или удалите фото."
        }
    }
}
