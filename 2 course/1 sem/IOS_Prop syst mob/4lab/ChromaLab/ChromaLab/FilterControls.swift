import SwiftUI
import UIKit

// MARK: - Одна настраиваемая строка фильтра

/// Универсальный UI-блок для всех шести ползунков.
/// @Binding связывает ползунок с конкретным свойством model.settings.
/// При изменении Double ImageEditorModel автоматически запускает preview.
struct FilterSlider: View {
    let title: String             // Понятная подпись для пользователя.
    let caption: String           // Имя Core Image фильтра для защиты лабы.
    let valueText: String         // Число рядом со слайдером.
    @Binding var value: Double    // Двухсторонняя связь с моделью.
    let range: ClosedRange<Double>
    let symbol: String            // SF Symbol слева от названия.

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .top, spacing: 8) {
                Image(systemName: symbol)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundColor(.cyan)
                    .frame(width: 24)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundColor(.white)
                    Text(caption)
                        .font(.caption2)
                        .foregroundColor(.white.opacity(0.6))
                }
                Spacer(minLength: 3)
                Text(valueText)
                    .font(.system(.subheadline, design: .monospaced))
                    .foregroundColor(.cyan)
                    .frame(minWidth: 52, alignment: .trailing)
                    .accessibilityHidden(true) // VoiceOver узнаёт значение из Slider.
            }
            // SwiftUI сам адаптирует длину Slider к свободной ширине.
            Slider(value: $value, in: range)
                .tint(.cyan)
                .accessibilityLabel(title)
                .accessibilityValue(valueText)
        }
        .padding(.vertical, 7)
    }
}

// MARK: - Готовые сочетания фильтров

/// Горизонтальный ScrollView необходим: на iPhone SE пять пресетов
/// не должны сжиматься до нечитаемых кнопок.
struct PresetsView: View {
    let apply: (FilterPreset) -> Void

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 9) {
                ForEach(FilterPreset.allCases) { preset in
                    Button {
                        apply(preset)
                    } label: {
                        Text(preset.rawValue)
                            .font(.caption.weight(.semibold))
                            .foregroundColor(.white)
                            .padding(.horizontal, 15)
                            .frame(minHeight: 44) // iOS: удобная область нажатия даже на маленьком экране.
                            .background(Color.white.opacity(0.1), in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Пресет: \(preset.rawValue)")
                }
            }
            .padding(.vertical, 2)
        }
    }
}

// MARK: - Панель Core Image

/// Весь UI настраивает поля FilterSettings, а сами CIFilter находятся
/// в ImageFilterEngine.swift (не в этой View!).
struct FiltersPanel: View {
    @ObservedObject var model: ImageEditorModel

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Label("Цветокоррекция", systemImage: "slider.horizontal.3")
                    .font(.headline)
                Spacer(minLength: 8)
                Button("Сбросить") { model.resetFilters() }
                    .font(.subheadline.weight(.medium))
                    .tint(.cyan)
            }
            PresetsView(apply: model.applyPreset)
            Divider().overlay(Color.white.opacity(0.1))

            // В Core Image hueAdjust.angle измеряется в радианах,
            // здесь показываем градусы — перевод происходит при рендере.
            FilterSlider(title: "Цветовой тон", caption: "CIHueAdjust",
                         valueText: "\(Int(model.settings.hue))°",
                         value: $model.settings.hue,
                         range: -180...180, symbol: "circle.lefthalf.filled")

            // Все три строки ниже управляют одним CIFilter.colorControls().
            FilterSlider(title: "Насыщенность", caption: "CIColorControls",
                         valueText: String(format: "%.2f", model.settings.saturation),
                         value: $model.settings.saturation,
                         range: 0...2, symbol: "drop.fill")
            FilterSlider(title: "Яркость", caption: "CIColorControls",
                         valueText: String(format: "%+.2f", model.settings.brightness),
                         value: $model.settings.brightness,
                         range: -1...1, symbol: "sun.max.fill")
            FilterSlider(title: "Контраст", caption: "CIColorControls",
                         valueText: String(format: "%.2f", model.settings.contrast),
                         value: $model.settings.contrast,
                         range: 0.5...2, symbol: "circle.righthalf.filled")

            // Два дополнительных фильтра сверх минимального требования лабы.
            FilterSlider(title: "Сепия", caption: "CISepiaTone",
                         valueText: String(format: "%.2f", model.settings.sepia),
                         value: $model.settings.sepia,
                         range: 0...1, symbol: "camera.filters")
            FilterSlider(title: "Виньетка", caption: "CIVignette",
                         valueText: String(format: "%.2f", model.settings.vignette),
                         value: $model.settings.vignette,
                         range: 0...2, symbol: "circle.dotted")
        }
        .padding(16)
        .background(Color.white.opacity(0.055), in: RoundedRectangle(cornerRadius: 20))
    }
}

// MARK: - Доступные цвета рисования

/// Отдельная модель одного цветового кружка. id — имя цвета для ForEach.
private struct InkSwatch: Identifiable {
    let name: String
    let color: UIColor
    var id: String { name }
}

// MARK: - Панель PencilKit

/// Все элементы изменяют DrawingStore, а не рисуют вручную поверх SwiftUI.
struct DrawingPanel: View {
    @ObservedObject var drawing: DrawingStore

    private let swatches: [InkSwatch] = [
        InkSwatch(name: "Жёлтый", color: .systemYellow),
        InkSwatch(name: "Белый", color: .white),
        InkSwatch(name: "Голубой", color: .systemCyan),
        InkSwatch(name: "Розовый", color: .systemPink),
        InkSwatch(name: "Красный", color: .systemRed),
        InkSwatch(name: "Чёрный", color: .black)
    ]

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Label("PencilKit · рисование", systemImage: "pencil.tip.crop.circle")
                .font(.headline)

            // Три инструмента делят доступную ширину; подписи короткие.
            HStack(spacing: 8) {
                ForEach(DrawingTool.allCases) { tool in
                    Button {
                        drawing.activeTool = tool
                    } label: {
                        VStack(spacing: 6) {
                            Image(systemName: tool.symbol)
                                .font(.system(size: 18))
                            Text(tool.rawValue)
                                .font(.caption2.weight(.medium))
                                .lineLimit(1)
                                .minimumScaleFactor(0.8)
                        }
                        .foregroundColor(drawing.activeTool == tool ? .black : .white)
                        .frame(maxWidth: .infinity)
                        .frame(minHeight: 52) // Высота остаётся доступной для пальца.
                        .background(drawing.activeTool == tool ? Color.cyan : Color.white.opacity(0.1),
                                    in: RoundedRectangle(cornerRadius: 12))
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(drawing.activeTool == tool ? .isSelected : [])
                }
            }

            // Палитра горизонтально скроллится, поэтому кнопки не выходят
            // за границы маленького экрана и крупного Dynamic Type.
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 13) {
                    ForEach(swatches) { swatch in
                        Button {
                            drawing.inkColor = swatch.color
                            // При выборе цвета переключаемся с ластика на перо.
                            if drawing.activeTool == .eraser { drawing.activeTool = .pen }
                        } label: {
                            Circle()
                                .fill(Color(uiColor: swatch.color))
                                .frame(width: 32, height: 32)
                                .padding(7) // Круг 32 pt + по 7 pt = 46-pt цель касания.
                                .overlay {
                                    Circle()
                                        .stroke(drawing.inkColor.isEqual(swatch.color)
                                            ? Color.cyan : Color.white.opacity(0.15), lineWidth: 2)
                                }
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Цвет: \(swatch.name)")
                    }
                }
                .padding(.vertical, 3)
            }

            HStack {
                Text("Толщина линии")
                    .font(.subheadline)
                Spacer(minLength: 8)
                Text("\(Int(drawing.lineWidth)) pt")
                    .font(.system(.subheadline, design: .monospaced))
                    .foregroundColor(.cyan)
            }
            // Меняет толщину НОВЫХ линий. Уже нарисованные не меняются.
            Slider(value: $drawing.lineWidth, in: 2...24)
                .tint(.cyan)
                .accessibilityLabel("Толщина линии")

            HStack(spacing: 8) {
                DrawingActionButton(title: "Назад", symbol: "arrow.uturn.backward", action: drawing.undo)
                DrawingActionButton(title: "Вперёд", symbol: "arrow.uturn.forward", action: drawing.redo)
                DrawingActionButton(title: "Очистить", symbol: "trash", action: drawing.clear)
            }
            Text("Рисуйте пальцем прямо по фотографии. В Simulator нажмите кнопку мыши и ведите указатель.")
                .font(.caption)
                .foregroundColor(.white.opacity(0.65))
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(16)
        .background(Color.white.opacity(0.055), in: RoundedRectangle(cornerRadius: 20))
    }
}

// MARK: - Кнопки Undo / Redo / Clear

/// Стандартный повторяющийся внешний вид управляющих кнопок.
private struct DrawingActionButton: View {
    let title: String
    let symbol: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Label(title, systemImage: symbol)
                .font(.caption.weight(.medium))
                .lineLimit(1)
                .minimumScaleFactor(0.75)
                .frame(maxWidth: .infinity)
                .frame(minHeight: 44) // Не только текст, но и вся кнопка принимает касания.
                .background(Color.white.opacity(0.1), in: RoundedRectangle(cornerRadius: 10))
        }
        .buttonStyle(.plain)
    }
}
