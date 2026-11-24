import PencilKit
import SwiftUI
import UIKit

// MARK: - Инструменты

/// Подписи и SF Symbols для трёх режимов PencilKit.
/// Каждый пункт соответствует реальному инструменту PKTool.
enum DrawingTool: String, CaseIterable, Identifiable {
    case pen = "Перо"
    case marker = "Маркер"
    case eraser = "Ластик"

    // Identifiable нужен SwiftUI-циклу ForEach в панели рисования.
    var id: String { rawValue }

    var symbol: String {
        switch self {
        case .pen: return "pencil.tip"
        case .marker: return "highlighter"
        case .eraser: return "eraser"
        }
    }
}

// MARK: - Холст, который переживает изменение размеров

/// PKDrawing хранит координаты линий В ПОИНТАХ холста (а не пикселях фото).
/// Без пересчёта при изменении bounds после изменения размеров окна штрихи
/// останутся на старых координатах и при сохранении окажутся смещены.
/// Поэтому при реальном изменении bounds масштабируем PKDrawing.
final class ResizablePencilCanvasView: PKCanvasView {
    private var previouslyLaidOutSize: CGSize = .zero

    override func layoutSubviews() {
        super.layoutSubviews()

        let newSize = bounds.size
        guard newSize.width > 1, newSize.height > 1 else { return }

        let oldSize = previouslyLaidOutSize
        // Запоминаем размер ДО изменения drawing, чтобы не зациклить layout.
        previouslyLaidOutSize = newSize
        guard oldSize.width > 1, oldSize.height > 1,
              oldSize != newSize,
              !drawing.strokes.isEmpty else { return }

        let transform = CGAffineTransform(scaleX: newSize.width / oldSize.width,
                                          y: newSize.height / oldSize.height)
        drawing = drawing.transformed(using: transform)

        // Старые Undo-операции хранят координаты до масштабирования;
        // после смены размера их безопаснее сбросить, чем искажать холст.
        undoManager?.removeAllActions()
    }
}

// MARK: - Снимок рисования для фонового сохранения

/// Не содержит UIView: его можно использовать после перехода в фоновую очередь.
/// Фиксирует именно те штрихи, которые существовали при нажатии «Сохранить».
struct DrawingSnapshot {
    let drawing: PKDrawing
    let canvasSize: CGSize

    /// Собирает один UIImage из изображения Core Image и прозрачного рисунка.
    /// Отношение сторон canvasSize совпадает с отрисованной фотографией.
    func composite(over filteredImage: UIImage) -> UIImage {
        guard canvasSize.width > 1, canvasSize.height > 1,
              !drawing.strokes.isEmpty else { return filteredImage }

        // PKDrawing.image масштабирует векторные штрихи до разрешения экспорта.
        // Масштаб по ширине и итоговое рисование на полном CGRect сохраняют
        // выравнивание фото и пера даже на Retina-дисплеях.
        let sourceRect = CGRect(origin: .zero, size: canvasSize)
        let scale = filteredImage.size.width / canvasSize.width
        let transparentInk = drawing.image(from: sourceRect, scale: scale)

        let format = UIGraphicsImageRendererFormat()
        format.scale = 1 // Точные пиксели фото, а не логические точки iPhone × 2/3.
        format.opaque = false // Сохраняем прозрачность исходного PNG, если она была.
        let exportRect = CGRect(origin: .zero, size: filteredImage.size)

        return UIGraphicsImageRenderer(size: filteredImage.size, format: format).image { _ in
            filteredImage.draw(in: exportRect)
            transparentInk.draw(in: exportRect)
        }
    }
}

// MARK: - Состояние и инструменты PencilKit

/// Один экземпляр PKCanvasView сохраняется на весь жизненный цикл экрана.
/// Иначе SwiftUI мог бы пересоздавать холст при каждом движении слайдера.
@MainActor
final class DrawingStore: ObservableObject {
    let canvas = ResizablePencilCanvasView(frame: .zero)

    // @Published заставляет панель рисования показывать активный инструмент.
    @Published var activeTool: DrawingTool = .pen { didSet { updateTool() } }
    @Published var inkColor: UIColor = .systemYellow { didSet { updateTool() } }
    @Published var lineWidth: Double = 6 { didSet { updateTool() } }

    init() {
        // Важнейшая настройка: изображение видно СКВОЗЬ прозрачный canvas.
        canvas.isOpaque = false
        canvas.backgroundColor = .clear

        // На физическом телефоне рисуем пальцем или Apple Pencil;
        // в iOS Simulator PencilKit получает события мыши как touch.
        canvas.drawingPolicy = .anyInput

        // Прокрутка/масштабирование самого PKCanvasView отключены.
        // Скролл всей страницы обеспечивает внешний SwiftUI ScrollView.
        canvas.isScrollEnabled = false
        canvas.minimumZoomScale = 1
        canvas.maximumZoomScale = 1
        canvas.contentInsetAdjustmentBehavior = .never
        canvas.clipsToBounds = true
        updateTool()
    }

    /// Перевод выбранного инструмента интерфейса в нативный PKTool.
    private func updateTool() {
        switch activeTool {
        case .pen:
            canvas.tool = PKInkingTool(.pen, color: inkColor, width: CGFloat(lineWidth))
        case .marker:
            canvas.tool = PKInkingTool(.marker, color: inkColor, width: CGFloat(lineWidth))
        case .eraser:
            canvas.tool = PKEraserTool(.vector)
        }
    }

    /// Действия PencilKit записывает в свой UndoManager автоматически.
    func undo() { canvas.undoManager?.undo() }
    func redo() { canvas.undoManager?.redo() }

    /// Обязателен при открытии другой фотографии: чужие штрихи не переносим.
    func clear() {
        canvas.drawing = PKDrawing()
        canvas.undoManager?.removeAllActions()
    }

    /// Вызывается строго из главного потока перед асинхронным экспортом.
    func snapshot() -> DrawingSnapshot {
        DrawingSnapshot(drawing: canvas.drawing, canvasSize: canvas.bounds.size)
    }
}

// MARK: - UIKit → SwiftUI

/// SwiftUI не умеет напрямую размещать PKCanvasView.
/// UIViewRepresentable вставляет UIKit-холст в ZStack поверх Image.
/// Устанавливать новый PKCanvasView в updateUIView НЕЛЬЗЯ:
/// это приведёт к потере штрихов при каждом изменении состояния.
struct PencilCanvas: UIViewRepresentable {
    let canvas: ResizablePencilCanvasView
    let enabled: Bool

    func makeUIView(context: Context) -> ResizablePencilCanvasView {
        // Единственный экземпляр создаёт DrawingStore; мы только отдаём его SwiftUI.
        canvas
    }

    func updateUIView(_ uiView: ResizablePencilCanvasView, context: Context) {
        // В режиме фильтров/сравнения касания не должны создавать линии.
        uiView.isUserInteractionEnabled = enabled
        if enabled && !uiView.isFirstResponder {
            // Для работы UndoManager PencilKit участвует в responder chain.
            DispatchQueue.main.async { [weak uiView] in
                guard let uiView, uiView.window != nil, uiView.isUserInteractionEnabled else { return }
                _ = uiView.becomeFirstResponder()
            }
        }
    }
}
