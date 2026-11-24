import PhotosUI
import SwiftUI
import UIKit

// MARK: - Встроенные изображения (для пустой медиатеки Simulator)

/// Каждому примеру соответствует .imageset в Assets.xcassets.
enum DemoPhoto: String, CaseIterable, Identifiable {
    case mountains = "Горы"
    case bird = "Птица"
    case earth = "Земля"

    var id: String { rawValue }
    var assetName: String {
        switch self {
        case .mountains: return "SampleMountains"
        case .bird: return "SampleBird"
        case .earth: return "SampleEarth"
        }
    }
    var symbol: String {
        switch self {
        case .mountains: return "mountain.2.fill"
        case .bird: return "bird.fill"
        case .earth: return "globe.europe.africa.fill"
        }
    }
}

/// Identifiable позволяет SwiftUI показывать и закрывать alert по объекту.
struct MessageAlert: Identifiable {
    let id = UUID()
    let title: String
    let detail: String
}

// MARK: - Модель приложения

/// Данные + действия экрана. ContentView только показывает модель и вызывает методы.
/// @MainActor: все @Published изменения состояния SwiftUI — в главном потоке.
@MainActor
final class ImageEditorModel: ObservableObject {
    @Published private(set) var originalImage: UIImage?  // Полный размер, нужен для экспорта.
    @Published private(set) var previewImage: UIImage?   // Уменьшенная версия с фильтрами.
    @Published private(set) var sourceName = ""           // Подпись под фотографией.
    @Published private(set) var imageID = UUID()         // Сигнал очистить рисунок при смене фото.

    // Любая регулировка слайдера вызывает schedulePreview().
    @Published var settings = FilterSettings() {
        didSet { schedulePreview() }
    }
    @Published private(set) var isLoading = false
    @Published private(set) var isSaving = false
    // Появляется в панели, если Core Image не сумел отрисовать preview.
    @Published private(set) var previewError = false
    @Published var alert: MessageAlert?

    private var previewSource: UIImage?                  // Уменьшенный НЕотфильтрованный кадр.
    private var pendingRender: DispatchWorkItem?         // Отложенная фоновая работа.
    // Одновременно рендерится не больше одного preview: на быстром Slider
    // несколько больших фильтров не будут расходовать память параллельно.
    private let previewQueue = DispatchQueue(label: "ru.sfedu.chromalab.preview", qos: .userInitiated)
    private var renderToken = 0                          // Номер версии настроек для защиты от гонок.
    private var selectionToken = 0                       // Защита от перестановки асинхронных импортов.
    private var saveToken = 0                            // Результат принадлежит текущему сохранению.

    init() {
        // Сразу открываем пример: экран не бывает пустым даже в новом Simulator.
        loadDemo(.mountains)
    }

    /// Открытие одного из трёх офлайн-изображений.
    func loadDemo(_ photo: DemoPhoto) {
        guard !isSaving else { return }
        selectionToken += 1 // Отменяем логически любой незавершённый импорт из PhotosPicker.
        isLoading = false
        guard let image = UIImage(named: photo.assetName) else {
            alert = MessageAlert(title: "Ошибка примера", detail: "Ресурс \(photo.assetName) отсутствует в Assets.xcassets.")
            return
        }
        openImage(image, named: photo.rawValue)
    }

    /// СИНХРОННО отмечаем новый выбор до запуска Task. Это устраняет
    /// редкую гонку: кнопка «Горы» нажата после выбора фото, но до того,
    /// как асинхронная Task вообще начала работу. Тогда побеждает «Горы».
    func beginPhotoImport() -> Int? {
        guard !isSaving else { return nil }
        selectionToken += 1
        isLoading = true
        return selectionToken
    }

    /// Получает Data из PhotosPicker асинхронно и НЕ декодирует её на UI-потоке.
    /// Токен назначается в beginPhotoImport (синхронно в .onChange), а не здесь.
    /// Благодаря этому последнее действие пользователя всегда имеет приоритет.
    func loadFromLibrary(_ item: PhotosPickerItem, request: Int) async {
        guard request == selectionToken, !isSaving else { return }
        do {
            // Пользователь может выбрать HEIC/JPEG/PNG; PhotosPicker отдаёт Data.
            // Сам селектор не требует разрешения на чтение всей медиатеки.
            guard let data = try await item.loadTransferable(type: Data.self) else {
                guard request == selectionToken else { return }
                isLoading = false
                alert = MessageAlert(title: "Импорт не выполнен", detail: PhotoImportError.unsupportedFormat.localizedDescription)
                return
            }
            guard request == selectionToken else { return }

            // Тяжёлая распаковка изображения и исправление EXIF orientation
            // выполняются на worker queue, чтобы ScrollView не зависал.
            DispatchQueue.global(qos: .userInitiated).async { [weak self] in
                let result = Result { try PhotoImportEngine.prepare(data) }
                DispatchQueue.main.async { [weak self] in
                    guard let self, request == self.selectionToken else { return }
                    self.isLoading = false
                    switch result {
                    case .success(let prepared):
                        self.installPhoto(prepared, named: "Моё фото")
                    case .failure(let error):
                        self.alert = MessageAlert(title: "Ошибка импорта", detail: error.localizedDescription)
                    }
                }
            }
        } catch {
            guard request == selectionToken else { return }
            isLoading = false
            alert = MessageAlert(title: "Ошибка импорта", detail: error.localizedDescription)
        }
    }

    /// Вызывается для демо, которое уже хранится в каталоге Assets.
    /// Порядок: проверить размер -> привести ориентацию -> уменьшить preview.
    private func openImage(_ image: UIImage, named name: String) {
        let size = ImageFilterEngine.pixelSize(of: image)
        guard size.width > 0, size.height > 0,
              size.width <= CGFloat(PhotoImportEngine.maximumSide),
              size.height <= CGFloat(PhotoImportEngine.maximumSide),
              size.width <= CGFloat(PhotoImportEngine.maximumPixels) / size.height else {
            alert = MessageAlert(title: "Фото слишком большое", detail: PhotoImportError.tooManyPixels.localizedDescription)
            return
        }
        let upright = ImageFilterEngine.normalized(image)
        installPhoto(PreparedPhoto(original: upright,
                                   preview: ImageFilterEngine.previewSource(for: upright)), named: name)
    }

    /// Атомарная смена фотографии: отмена старого рендера, сброс фильтров
    /// и новый imageID, чтобы ContentView очистил PKCanvasView.
    private func installPhoto(_ photo: PreparedPhoto, named name: String) {
        pendingRender?.cancel()
        pendingRender = nil
        renderToken += 1
        originalImage = photo.original
        previewSource = photo.preview
        previewImage = photo.preview
        previewError = false
        sourceName = name
        // @Published.didSet запускает schedulePreview() только при необходимости.
        if settings != FilterSettings() { settings = FilterSettings() }
        imageID = UUID()
    }

    /// Возвращает hue, brightness, contrast и остальные настройки в нейтральные.
    func resetFilters() { settings = FilterSettings() }

    /// Готовые комбинации параметров для демонстрации фильтров на защите.
    func applyPreset(_ preset: FilterPreset) { settings = preset.settings }

    /// Экспорт с фиксацией текущего изображения/фильтров/штрихов.
    /// Тяжёлый рендер выполняется не на UI-потоке — интерфейс не зависает.
    func save(using drawing: DrawingStore) {
        guard let source = originalImage, !isSaving, !isLoading else { return }
        isSaving = true
        saveToken += 1
        let currentSave = saveToken

        // Создаём snapshot ДО ухода с главного потока, чтобы избежать гонок
        // при изменении слайдеров/штрихов во время сохранения.
        let chosenSettings = settings
        let chosenDrawing = drawing.snapshot()

        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            guard let filtered = ImageFilterEngine.render(source, settings: chosenSettings) else {
                DispatchQueue.main.async { [weak self] in
                    guard let self, self.saveToken == currentSave else { return }
                    self.isSaving = false
                    self.alert = MessageAlert(title: "Ошибка фильтра", detail: "Не удалось обработать исходное изображение.")
                }
                return
            }

            // PencilKit хранит векторные штрихи: итог создаётся в полном разрешении.
            let completed = chosenDrawing.composite(over: filtered)

            // Системный PhotoKit вызываем на main: запрос разрешения на
            // добавление фото должен быть согласован с жизненным циклом UI.
            // Сам ресурсозатратный расчёт уже выполнен на worker queue.
            DispatchQueue.main.async {
                PhotoLibrarySaver.save(completed) { [weak self] result in
                    // PhotoLibrarySaver возвращает callback на main, но Task
                    // явно привязывает обработку UI к главному актору.
                    Task { @MainActor [weak self] in
                        guard let self, self.saveToken == currentSave else { return }
                        self.isSaving = false
                        switch result {
                        case .success:
                            self.alert = MessageAlert(title: "Сохранено", detail: "Готовое изображение добавлено в приложение «Фото».")
                        case .failure(let error):
                            self.alert = MessageAlert(title: "Ошибка сохранения", detail: error.localizedDescription)
                        }
                    }
                }
            }
        }
    }

    /// Debounce 100 мс: во время перетаскивания Slider не запускаем каждое
    /// микроскопическое изменение. renderToken не позволяет устаревшему
    /// вычислению перезаписать новое или затереть только что открытое фото.
    private func schedulePreview() {
        renderToken += 1
        let token = renderToken
        pendingRender?.cancel()
        guard let source = previewSource else { return }
        let chosenSettings = settings

        let work = DispatchWorkItem { [weak self] in
            let output = ImageFilterEngine.render(source, settings: chosenSettings)
            DispatchQueue.main.async { [weak self] in
                guard let self, self.renderToken == token else { return }
                self.previewImage = output ?? source
                self.previewError = (output == nil)
            }
        }
        pendingRender = work
        previewQueue.asyncAfter(deadline: .now() + .milliseconds(100), execute: work)
    }
}

// MARK: - Пресеты обработки

/// Пресет — это НЕ отдельный алгоритм, а набор значений тех же Core Image фильтров.
enum FilterPreset: String, CaseIterable, Identifiable {
    case clean = "Исходный"
    case warm = "Тёплый"
    case film = "Кино"
    case mono = "Ч/Б"
    case pop = "Неон"

    var id: String { rawValue }

    var settings: FilterSettings {
        var settings = FilterSettings()
        switch self {
        case .clean: break
        case .warm:
            settings.hue = -8
            settings.saturation = 1.15
            settings.sepia = 0.22
        case .film:
            settings.contrast = 1.35
            settings.saturation = 0.72
            settings.vignette = 1.1
        case .mono:
            settings.saturation = 0
            settings.contrast = 1.2
        case .pop:
            settings.hue = 35
            settings.saturation = 1.8
            settings.contrast = 1.25
        }
        return settings
    }
}
