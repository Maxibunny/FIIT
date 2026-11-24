import CoreImage
import CoreImage.CIFilterBuiltins
import ImageIO
import UIKit

// MARK: - Параметры Core Image

/// Все настройки удобно хранить в одном value type.
/// Equatable нужен SwiftUI для .onChange(of: model.settings).
/// Нейтральные параметры: hue=0, saturation=1, brightness=0, contrast=1,
/// sepia=0, vignette=0 (они не меняют исходную фотографию).
struct FilterSettings: Equatable {
    var hue: Double = 0              // Градусы [-180, 180].
    var saturation: Double = 1       // Насыщенность [0, 2]; 0 = чёрно-белое.
    var brightness: Double = 0       // Яркость [-1, 1].
    var contrast: Double = 1         // Контраст [0.5, 2].
    var sepia: Double = 0            // CISepiaTone [0, 1].
    var vignette: Double = 0         // CIVignette [0, 2].
}

// MARK: - Фильтры, ориентация, ресайз

/// Обработчик НЕ хранит настройки пользователя: получает их как аргумент.
/// Один и тот же код применяется к preview и полноразмерному экспорту.
enum ImageFilterEngine {
    // CIContext дорогой в создании. Общий контекст пригоден для повторных рендеров.
    // В iOS Simulator, особенно на виртуальных машинах без Metal,
    // используем программный рендерер для совместимости.
    // На настоящем iPhone Core Image может использовать GPU.
    #if targetEnvironment(simulator)
    private static let context = CIContext(options: [.useSoftwareRenderer: true])
    #else
    private static let context = CIContext(options: [.useSoftwareRenderer: false])
    #endif

    /// Реальное разрешение UIImage в пикселях (UIImage.size выражен в pt).
    /// EXIF-поворот на 90 градусов меняет ширину и высоту местами.
    static func pixelSize(of image: UIImage) -> CGSize {
        guard let cg = image.cgImage else {
            return CGSize(width: image.size.width * image.scale,
                          height: image.size.height * image.scale)
        }
        let sideWays: Bool
        switch image.imageOrientation {
        case .left, .leftMirrored, .right, .rightMirrored: sideWays = true
        default: sideWays = false
        }
        return sideWays
            ? CGSize(width: cg.height, height: cg.width)
            : CGSize(width: cg.width, height: cg.height)
    }

    /// Фильтры всегда применяются к исходному кадру, а не по цепочке
    /// предыдущих сохранений. Это избегает накопления ошибок округления.
    static func render(_ image: UIImage, settings: FilterSettings) -> UIImage? {
        // Открытие/экспорт без эффектов: возвращаем исходник без лишнего
        // GPU-рендера и сохранения в новый буфер пикселей.
        if settings == FilterSettings() { return image }
        guard let input = CIImage(image: image) else { return nil }
        var processed = input

        // hueAdjust принимает угол в радианах (в UI он показан в градусах).
        if settings.hue != 0 {
            let filter = CIFilter.hueAdjust()
            filter.inputImage = processed
            filter.angle = Float(settings.hue * .pi / 180)
            guard let output = filter.outputImage else { return nil }
            processed = output
        }

        // colorControls меняет независимо три свойства одного изображения.
        if settings.saturation != 1 || settings.brightness != 0 || settings.contrast != 1 {
            let filter = CIFilter.colorControls()
            filter.inputImage = processed
            filter.saturation = Float(settings.saturation)
            filter.brightness = Float(settings.brightness)
            filter.contrast = Float(settings.contrast)
            guard let output = filter.outputImage else { return nil }
            processed = output
        }

        // Дополнительное требование лабы: произвольный третий фильтр.
        if settings.sepia > 0.001 {
            let filter = CIFilter.sepiaTone()
            filter.inputImage = processed
            filter.intensity = Float(settings.sepia)
            guard let output = filter.outputImage else { return nil }
            processed = output
        }

        // Необязательная виньетка: затемнение краёв кадра.
        if settings.vignette > 0.001 {
            let filter = CIFilter.vignette()
            filter.inputImage = processed
            filter.intensity = Float(settings.vignette)
            filter.radius = Float(min(input.extent.width, input.extent.height) * 0.45)
            guard let output = filter.outputImage else { return nil }
            processed = output
        }

        // Обрезаем по границам исходника; фильтры иногда создают
        // бесконечные или расширенные CIImage extent.
        guard let result = context.createCGImage(processed, from: input.extent) else { return nil }
        return UIImage(cgImage: result, scale: 1, orientation: .up)
    }

    /// Экранным слайдерам достаточно уменьшенного preview: это экономит
    /// память/батарею. Полный оригинал отдельно остаётся для экспорта.
    static func previewSource(for image: UIImage, maximumSide: CGFloat = 1000) -> UIImage {
        // Для уже нормализованного снимка UIImage.size соответствует количеству пикселей.
        // Небольшое preview снижает нагрузку при непрерывном движении ползунков.
        let maxSide = max(image.size.width, image.size.height)
        guard maxSide > maximumSide else { return image }
        let scale = maximumSide / maxSide
        let target = CGSize(width: max(1, (image.size.width * scale).rounded()),
                            height: max(1, (image.size.height * scale).rounded()))
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = false
        return UIGraphicsImageRenderer(size: target, format: format).image { _ in
            image.draw(in: CGRect(origin: .zero, size: target))
        }
    }

    /// Нормализуем EXIF orientation, чтобы все составляющие изображения
    /// использовали систему координат с началом в левом верхнем углу.
    /// Для обычного UIImage с orientation=.up и scale=1 копия не нужна.
    static func normalized(_ image: UIImage) -> UIImage {
        if image.imageOrientation == .up && image.scale == 1 { return image }

        // Берём cgImage pixel dimensions вместо image.size в pt, иначе
        // снимки с UIImage.scale=2/3 неожиданно теряют разрешение.
        let target = pixelSize(of: image)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = false
        return UIGraphicsImageRenderer(size: target, format: format).image { _ in
            image.draw(in: CGRect(origin: .zero, size: target))
        }
    }
}


// MARK: - Безопасный импорт из PhotosPicker

/// Результат единовременной подготовки на фоновой очереди.
/// После подготовки один UIImage идёт в экспорт, а второй — в быстрый preview.
/// Объект не меняется после создания, поэтому его безопасно передать модели.
struct PreparedPhoto {
    let original: UIImage
    let preview: UIImage
}

/// Ошибки преобразуются в понятные сообщения для Alert, а не в молчаливый сбой.
enum PhotoImportError: LocalizedError {
    case tooLargeFile
    case unsupportedFormat
    case tooManyPixels
    case cannotDecode

    var errorDescription: String? {
        switch self {
        case .tooLargeFile:
            return "Файл больше 80 МБ. Выберите JPEG, HEIC или PNG меньшего размера."
        case .unsupportedFormat:
            return "Не удалось прочитать структуру фото. Выберите JPEG, HEIC или PNG."
        case .tooManyPixels:
            return "Поддерживаются фотографии до 13 мегапикселей и до 9000 пикселей по стороне. Для фото 48 МП сначала уменьшите размер."
        case .cannotDecode:
            return "Не удалось декодировать изображение. Возможно, файл повреждён или формат не поддерживается устройством."
        }
    }
}

/// Отдельный сервис занимается тяжёлыми операциями, а НЕ View.
/// Прежде чем выделять память под UIImage, читаем только метаданные ImageIO.
/// Так изображение на 100+ МП не вынудит приложение создавать огромный буфер.
enum PhotoImportEngine {
    static let maximumPixels = 13_000_000
    static let maximumSide = 9_000
    static let maximumBytes = 80 * 1024 * 1024

    static func prepare(_ data: Data) throws -> PreparedPhoto {
        // Шаг 1. Предварительный лимит сжатого файла — ещё до декодирования.
        guard !data.isEmpty, data.count <= maximumBytes else {
            throw PhotoImportError.tooLargeFile
        }

        // Шаг 2. kCGImageSourceShouldCache=false позволяет получить EXIF-метаданные
        // без принудительной полной распаковки изображения в память.
        let options: CFDictionary = [kCGImageSourceShouldCache: false] as CFDictionary
        guard let source = CGImageSourceCreateWithData(data as CFData, options),
              CGImageSourceGetCount(source) > 0,
              let metadata = CGImageSourceCopyPropertiesAtIndex(source, 0, options) as NSDictionary?,
              let width = (metadata[kCGImagePropertyPixelWidth as NSString] as? NSNumber)?.intValue,
              let height = (metadata[kCGImagePropertyPixelHeight as NSString] as? NSNumber)?.intValue,
              width > 0, height > 0 else {
            throw PhotoImportError.unsupportedFormat
        }

        // Деление вместо width*height предотвращает переполнение целого числа
        // на ошибочных метаданных и не даёт распаковать гигантскую фотографию.
        guard width <= maximumSide, height <= maximumSide,
              width <= maximumPixels / height else {
            throw PhotoImportError.tooManyPixels
        }

        // Шаг 3. UIImage понимает EXIF orientation, но сохраняет её как свойство.
        // Нормализуем кадр: экран, Core Image и PencilKit работают в одной
        // системе координат, без поворотов в разные стороны.
        guard let loaded = UIImage(data: data) else { throw PhotoImportError.cannotDecode }
        let normalized = ImageFilterEngine.normalized(loaded)

        // Шаг 4. Для Slider строим отдельную копию до 1000 px.
        // Полное разрешение остаётся доступно только для кнопки «Сохранить».
        let preview = ImageFilterEngine.previewSource(for: normalized)
        return PreparedPhoto(original: normalized, preview: preview)
    }
}
