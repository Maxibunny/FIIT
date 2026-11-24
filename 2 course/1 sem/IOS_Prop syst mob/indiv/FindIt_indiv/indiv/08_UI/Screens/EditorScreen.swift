// EditorScreen.swift
// Назначение: Создание и редактирование объявлений.
// Критерии индивидуального задания: [UI-ADAPT-4][MEDIA-LOCAL-4][MAPS-5][DEVICE-5].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: Создание: заполнение формы → проверка → сохранение фото → DataStore.save → Core Data.

import SwiftUI
import MapKit
import CoreLocation
import PhotosUI
import UIKit

// [UI-ADAPT-4 + MEDIA-LOCAL-4 + MAPS-5 + DEVICE-5] Форма, камера, альбом и карта.

// [UI-ADAPT-4 + UI-NEW-2 + MEDIA-LOCAL-4 + MAPS-5 + DEVICE-5] Create/edit flow.
// Form provides scrollable layout and a safe-area-aware Save button on small iPhones.
struct EditorScreen: View {
    @EnvironmentObject private var store: DataStore
    @Environment(\.dismiss) private var dismiss
    @AppStorage("findit.owner") private var owner = "Пользователь"
    let editing: FoundItem?
    @State private var title: String
    @State private var note: String
    @State private var kind: String
    @State private var contactField: String
    @State private var point: CLLocationCoordinate2D?
    @State private var camera: MapCameraPosition = .automatic
    @State private var selection: PhotosPickerItem?
    @State private var imageData: Data?
    @State private var previewImage: UIImage?
    @State private var loading = false
    @State private var showCamera = false
    @State private var removeExistingPhoto = false
    @State private var awaitingCurrentLocation = false
    @State private var alertText: String?
    @State private var photoTask: Task<Void, Never>?
    private var valid: Bool {
        ListingValidator.canSubmit(title: title, description: note,
            coordinateIsSet: point.map(CLLocationCoordinate2DIsValid) ?? false) &&
        (1...80).contains(owner.trimmingCharacters(in: .whitespacesAndNewlines).count) &&
        contactField.count <= 120 && !loading
    }

    init(editing: FoundItem? = nil) {
        self.editing = editing
        _title = State(initialValue: editing?.title ?? "")
        _note = State(initialValue: editing?.note ?? "")
        _kind = State(initialValue: editing?.kind ?? "Потеряно")
        _contactField = State(initialValue: editing?.contact ?? UserDefaults.standard.string(forKey: "findit.contact") ?? "")
        _point = State(initialValue: editing?.coordinate)
    }
    var body: some View {
        Form {
            Section {
                VStack(alignment: .leading, spacing: 8) {
                    Text(editing == nil ? "Создадим объявление" : "Обновим объявление")
                        .font(.system(.title2, design: .rounded, weight: .bold))
                    Text("Несколько деталей помогут быстрее найти владельца.")
                        .font(.subheadline).foregroundStyle(.secondary)
                }.padding(.vertical, 8)
            }
            Section("Что произошло") {
                Picker("Тип", selection: $kind) {
                    Text("Потерял(а)").tag("Потеряно")
                    Text("Нашёл(ла)").tag("Найдено")
                }.pickerStyle(.segmented)
            }
            Section("Информация о вещи") {
                TextField("Название, например: связка ключей", text: $title)
                    .textInputAutocapitalization(.sentences)
                TextField("Где, когда и какие приметы?", text: $note, axis: .vertical)
                    .lineLimit(3...7)
                HStack {
                    Text("Укажите приметы, но не публикуйте секретные данные")
                    Spacer()
                    Text("\(title.count)/90")
                }.font(.caption2).foregroundStyle(title.count > 90 ? Color.red : Color.secondary)
                if note.count > 2000 { Text("Описание не должно превышать 2000 символов").font(.caption).foregroundStyle(.red) }
            }
            Section("Контакты для связи") {
                if !(1...80).contains(owner.trimmingCharacters(in: .whitespacesAndNewlines).count) {
                    Text("Введите имя автора (1–80 символов) во вкладке «Профиль».")
                        .font(.caption).foregroundStyle(.red)
                }
                TextField("Телефон или email (необязательно)", text: $contactField)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                Text("Контакт увидят другие пользователи. Не указывайте секретные данные.")
                    .font(.caption).foregroundStyle(.secondary)
                if contactField.count > 120 { Text("Не более 120 символов").font(.caption).foregroundStyle(.red) }
            }
            Section("Фото (необязательно)") {
                // [MEDIA-LOCAL-4 + DEVICE-5] PhotosPicker works on Simulator; Camera on a real phone.
                HStack(spacing: 14) {
                    PhotosPicker(selection: $selection, matching: .images) {
                        Label("Галерея", systemImage: "photo.on.rectangle")
                    }
                    if UIImagePickerController.isSourceTypeAvailable(.camera) {
                        Button {
                            photoTask?.cancel(); selection = nil; loading = false
                            showCamera = true
                        } label: { Label("Камера", systemImage: "camera") }
                    }
                }
                if loading { ProgressView("Обработка изображения...") }
                if let previewImage {
                    Image(uiImage: previewImage).resizable().scaledToFit().frame(maxWidth: .infinity).frame(maxHeight: 190)
                } else if !removeExistingPhoto, let editing, let previous = store.photo(editing.photo, thumbnail: false) {
                    Image(uiImage: previous).resizable().scaledToFit().frame(maxWidth: .infinity).frame(maxHeight: 190)
                }
                if previewImage != nil || (editing?.photo != nil && !removeExistingPhoto) {
                    Button(role: .destructive) {
                        photoTask?.cancel(); loading = false
                        imageData = nil; previewImage = nil; removeExistingPhoto = true; selection = nil
                    } label: { Label("Убрать фотографию", systemImage: "trash") }
                }
            }
            Section("Отметьте место на карте") {
                // [MAPS-5] MapReader converts screen tap into geographic coordinate.
                MapReader { proxy in
                    Map(position: $camera) {
                        if let point { Marker("Здесь", coordinate: point).tint(FindItTheme.teal) }
                        UserAnnotation()
                    }
                    .onTapGesture { location in
                        if let location = proxy.convert(location, from: .local), CLLocationCoordinate2DIsValid(location) {
                            point = location; awaitingCurrentLocation = false
                        }
                    }
                }
                .frame(height: 238)
                .clipShape(RoundedRectangle(cornerRadius: 14))
                HStack {
                    Label(point == nil ? "Коснитесь карты для выбора точки" : "Точка выбрана", systemImage: point == nil ? "hand.tap" : "checkmark.circle.fill")
                        .font(.caption).foregroundStyle(point == nil ? Color.secondary : FindItTheme.teal)
                    Spacer()
                    Button("Моё место") {
                        // Location permission is asynchronous: finish selection in onReceive.
                        awaitingCurrentLocation = true
                        store.location.request()
                        if let location = store.location.position { point = location; focus(location); awaitingCurrentLocation = false }
                    }.font(.caption.weight(.semibold))
                }
                if awaitingCurrentLocation { ProgressView("Определяем позицию...").font(.caption) }
                if let error = store.location.errorMessage {
                    Text(error).font(.caption).foregroundStyle(.secondary)
                }
            }
        }
        .scrollDismissesKeyboard(.interactively)
        .safeAreaInset(edge: .bottom) {
            Button(action: submit) {
                HStack {
                    Image(systemName: "checkmark.circle.fill")
                    Text(editing == nil ? "Опубликовать объявление" : "Сохранить изменения")
                }
                .font(.subheadline.weight(.bold))
                .frame(maxWidth: .infinity).frame(height: 50)
            }
            .buttonStyle(.borderedProminent)
            .disabled(!valid)
            .padding(.horizontal, 16).padding(.vertical, 9)
            .background(.regularMaterial)
        }
        .navigationTitle(editing == nil ? "Новое объявление" : "Редактирование")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Закрыть") { dismiss() } } }
        .onAppear {
            if let point { focus(point) }
            else if let current = store.location.position { focus(current) }
            else if let first = store.items.first { focus(first.coordinate) }
            else { camera = .region(MKCoordinateRegion(center: CLLocationCoordinate2D(latitude: 47.23, longitude: 39.72), span: MKCoordinateSpan(latitudeDelta: 0.07, longitudeDelta: 0.07))) }
        }
        .onReceive(store.location.$position) { current in
            if let current, CLLocationCoordinate2DIsValid(current) {
                let selecting = awaitingCurrentLocation
                if selecting { point = current; awaitingCurrentLocation = false }
                if point == nil || selecting { focus(current) }
            }
        }
        .onReceive(store.location.$errorMessage) { error in
            if error != nil { awaitingCurrentLocation = false }
        }
        .onChange(of: selection) { _, newValue in
            photoTask?.cancel()
            guard let newValue else { loading = false; return }
            loading = true
            photoTask = Task {
                do {
                    guard let loaded = try await newValue.loadTransferable(type: Data.self) else {
                        if !Task.isCancelled { alertText = "Файл не удалось открыть."; loading = false }; return
                    }
                    guard !Task.isCancelled else { return }
                    guard loaded.count <= 20 * 1024 * 1024, let smallPreview = ImagePreview.make(from: loaded) else {
                        alertText = "Выберите изображение до 20 МБ."; loading = false; return
                    }
                    previewImage = smallPreview; imageData = loaded
                    removeExistingPhoto = false; loading = false
                } catch { if !Task.isCancelled { alertText = error.localizedDescription; loading = false } }
            }
        }
        .onDisappear { photoTask?.cancel() }
        .sheet(isPresented: $showCamera) { CameraPicker { data in
            if data.count <= 20 * 1024 * 1024, let preview = ImagePreview.make(from: data) {
                previewImage = preview; imageData = data; removeExistingPhoto = false
            }
            else { alertText = "Снимок не удалось обработать." }
        } }
        .alert("Ошибка", isPresented: Binding(get: { alertText != nil }, set: { if !$0 { alertText = nil } })) {
            Button("Понятно") { alertText = nil }
        } message: { Text(alertText ?? "") }
    }
    private func focus(_ coordinate: CLLocationCoordinate2D) {
        camera = .region(MKCoordinateRegion(center: coordinate, span: MKCoordinateSpan(latitudeDelta: 0.02, longitudeDelta: 0.02)))
    }
    private func submit() {
        guard let title = ListingValidator.validatedTitle(title), let point, valid else { return }
        // [DATA-SYNC-4 + MEDIA-LOCAL-4] Write image first; rollback unused file if Core Data save fails.
        let previousName = editing?.photo
        let newName: String?
        if let imageData { newName = store.storePhoto(imageData); if newName == nil { return } }
        else { newName = removeExistingPhoto ? nil : previousName }
        var item = editing ?? FoundItem(title: title, note: note, kind: kind, lat: point.latitude, lon: point.longitude, owner: owner, ownerID: store.ownerID)
        item.title = title; item.note = note; item.kind = kind
        item.lat = point.latitude; item.lon = point.longitude; item.photo = newName
        item.contact = contactField.trimmingCharacters(in: .whitespacesAndNewlines)
        if store.save(item) {
            if let old = previousName, old != newName { store.discardPhotoIfUnused(old) }
            dismiss()
        } else if let newName, newName != previousName { store.discardPhotoIfUnused(newName) }
    }
}
