import PhotosUI
import SwiftUI

// MARK: - Переключение режимов

/// От выбора режима зависит, получает ли PencilKit касания пользователя.
private enum EditorMode: String, CaseIterable {
    case filters = "Фильтры"
    case draw = "Рисование"
}

// MARK: - Главный экран

/// ContentView показывает редактор и связывает UI с ImageEditorModel.
/// Основной путь данных:
/// PhotosPicker/пример -> ImageEditorModel -> Core Image -> photoStage
/// -> DrawingStore/PKCanvasView -> PhotoLibrarySaver -> системная «Фото».
struct ContentView: View {
    @StateObject private var model = ImageEditorModel()  // Оригинал, фильтры, сохранение.
    @StateObject private var drawing = DrawingStore()    // Отдельный прозрачный PencilKit-холст.
    @State private var selectedPhoto: PhotosPickerItem?  // Системная выбранная фотография.
    @State private var mode: EditorMode = .filters        // Вкладка под фотографией.
    @State private var isShowingOriginal = false         // Сравнение «до/после».

    private let background = Color(red: 0.055, green: 0.075, blue: 0.11)

    var body: some View {
        // NavigationStack создаёт системный верхний бар с кнопкой экспорта.
        NavigationStack {
            // ScrollView вместо фиксированной высоты экрана:
            // все блоки доступны даже на iPhone SE и при крупном шрифте.
            ScrollView(showsIndicators: true) {
                VStack(alignment: .leading, spacing: 15) {
                    titleBlock
                    photoActions
                    demoImagesRow
                    modeSelector
                    photoStage
                    compareRow

                    // Панели показываются по очереди: экран не перегружен.
                    if mode == .filters {
                        FiltersPanel(model: model)
                            .disabled(model.isSaving || model.isLoading)
                    } else {
                        DrawingPanel(drawing: drawing)
                            .disabled(model.isSaving || model.isLoading)
                    }
                    footer
                }
                .frame(maxWidth: 600) // На широком окне не растягиваем контент слишком сильно.
                .padding(.horizontal, 16)
                .padding(.vertical, 14)
                .frame(maxWidth: .infinity)
            }
            .background(background.ignoresSafeArea())
            .navigationTitle("CHROMA LAB")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button {
                        model.save(using: drawing)
                    } label: {
                        if model.isSaving {
                            ProgressView().tint(.cyan)
                        } else {
                            Image(systemName: "square.and.arrow.down")
                                .font(.system(size: 17, weight: .semibold))
                        }
                    }
                    .disabled(!canSave)
                    .accessibilityLabel("Сохранить результат в Фото")
                }
            }
            .tint(.cyan)
        }
        // Вся активная работа с фото прекращает приём рисования и настройку
        // ползунков: при сохранении экспортируем согласованный snapshot.
        // Все ошибки импорта/фильтра/PhotoKit приходят из одной модели.
        .alert(item: $model.alert) { alert in
            Alert(title: Text(alert.title),
                  message: Text(alert.detail),
                  dismissButton: .default(Text("OK")))
        }
        // Изменение выбора в системном PhotosPicker -> загрузка Data.
        .onChange(of: selectedPhoto) { newItem in
            // Сбрасываем выбранный item СРАЗУ. Иначе повторный выбор того же
            // самого снимка не вызовет onChange (PhotosPickerItem == прошлому).
            guard let newItem else { return }
            selectedPhoto = nil
            // Номер операции выдаётся синхронно до запуска Task; поэтому
            // мгновенное переключение на встроенное фото отменит старую загрузку.
            guard let request = model.beginPhotoImport() else { return }
            Task { await model.loadFromLibrary(newItem, request: request) }
        }
        // Сменилось фото (а не слайдер): очищаем чужие штрихи.
        .onChange(of: model.imageID) { _ in
            drawing.clear()
            isShowingOriginal = false
        }
        // Пользователь настраивает фильтры: показываем «ПОСЛЕ».
        .onChange(of: model.settings) { _ in
            isShowingOriginal = false
        }
    }

    /// Во время импорта или сохранения кнопки экспорта неактивны.
    private var canSave: Bool {
        model.originalImage != nil && !model.isLoading && !model.isSaving
    }

    // MARK: - Заголовок

    private var titleBlock: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text("Твоя фотография — твои цвета")
                .font(.title2.bold())
                .foregroundColor(.white)
                .fixedSize(horizontal: false, vertical: true)
            Text("Core Image  ·  PencilKit  ·  Photos")
                .font(.subheadline)
                .foregroundColor(.white.opacity(0.6))
        }
    }

    // MARK: - Выбор фото / сохранение

    private var photoActions: some View {
        HStack(spacing: 10) {
            // PhotosPicker сам открывает системный селектор изображений.
            // Не нужен NSPhotoLibraryUsageDescription для простого выбора.
            PhotosPicker(selection: $selectedPhoto, matching: .images) {
                Label("Открыть фото", systemImage: "photo.on.rectangle.angled")
                    .frame(maxWidth: .infinity)
                    .modifier(ActionLabelStyle(foreground: .black, background: .cyan))
            }
            .disabled(model.isLoading || model.isSaving)

            Button {
                model.save(using: drawing)
            } label: {
                HStack(spacing: 6) {
                    if model.isSaving { ProgressView().tint(.white) }
                    else { Image(systemName: "square.and.arrow.down") }
                    Text(model.isSaving ? "Сохраняю…" : "Сохранить")
                }
                .frame(maxWidth: .infinity)
                .modifier(ActionLabelStyle(foreground: .white,
                                           background: Color.white.opacity(0.12)))
            }
            .disabled(!canSave)
        }
        .buttonStyle(.plain)
    }

    // MARK: - Офлайн-изображения для Simulator

    private var demoImagesRow: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("ПРОВЕРИТЬ НА ПРИМЕРАХ")
                    .font(.caption2.bold())
                    .tracking(1.1)
                Spacer(minLength: 8)
                Text("Листай →")
                    .font(.caption2)
            }
            .foregroundColor(.white.opacity(0.6))

            // Горизонтальный ScrollView не сжимает кнопки на iPhone шириной 320 pt.
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(DemoPhoto.allCases) { photo in
                        Button {
                            // Снятие выбора важно: можно заново выбрать тот же файл
                            // в системном picker после использования примера.
                            selectedPhoto = nil
                            model.loadDemo(photo)
                        } label: {
                            Label(photo.rawValue, systemImage: photo.symbol)
                                .font(.subheadline.weight(.medium))
                                .frame(minWidth: 108)
                                .padding(.horizontal, 12)
                                .frame(minHeight: 44) // Нажатие не меньше рекомендованной высоты.
                                .background(model.sourceName == photo.rawValue
                                    ? Color.cyan.opacity(0.23) : Color.white.opacity(0.07),
                                    in: RoundedRectangle(cornerRadius: 12))
                                .foregroundColor(model.sourceName == photo.rawValue ? .cyan : .white)
                        }
                        // Демонстрационные фотографии разрешено выбирать даже
                        // при медленной загрузке iCloud: loadDemo отменит импорт.
                        .disabled(model.isSaving)
                        .buttonStyle(.plain)
                    }
                }
                .padding(.vertical, 2)
            }
        }
    }

    // MARK: - Выбор режима

    private var modeSelector: some View {
        HStack(spacing: 5) {
            ForEach(EditorMode.allCases, id: \.self) { newMode in
                Button {
                    mode = newMode
                    isShowingOriginal = false
                } label: {
                    Label(newMode.rawValue,
                          systemImage: newMode == .filters ? "slider.horizontal.3" : "pencil.tip")
                        .font(.subheadline.weight(.semibold))
                        .lineLimit(1)
                        .minimumScaleFactor(0.85)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                        .foregroundColor(mode == newMode ? .black : .white)
                        .background(mode == newMode ? Color.cyan : Color.clear,
                                    in: RoundedRectangle(cornerRadius: 12))
                }
                .buttonStyle(.plain)
                .disabled(model.isSaving || model.isLoading)
                .accessibilityAddTraits(mode == newMode ? .isSelected : [])
            }
        }
        .padding(4)
        .background(Color.white.opacity(0.09), in: RoundedRectangle(cornerRadius: 16))
    }

    // MARK: - Фотография + PencilKit

    /// GeometryReader измеряет ФАКТИЧЕСКУЮ ширину блока; UIImage и
    /// UIViewRepresentable получают совершенно одинаковые размеры.
    /// Рисование доступно только в режиме «Рисование» и только для «ПОСЛЕ».
    private var photoStage: some View {
        GeometryReader { geometry in
            if let image = isShowingOriginal ? model.originalImage : model.previewImage {
                let reference = model.originalImage?.size ?? image.size
                let fitted = fittedSize(for: reference,
                                        inside: CGSize(width: geometry.size.width - 16,
                                                       height: geometry.size.height - 16))
                ZStack {
                    RoundedRectangle(cornerRadius: 20)
                        .fill(Color.white.opacity(0.045))
                    ZStack {
                        Image(uiImage: image)
                            .resizable()
                            .interpolation(.high)
                            .frame(width: fitted.width, height: fitted.height)

                        // Прозрачный холст кладём ПОВЕРХ изображения с тем
                        // же размером, иначе экспорт сместит штрихи.
                        PencilCanvas(canvas: drawing.canvas,
                                     enabled: mode == .draw && !isShowingOriginal
                                              && !model.isSaving && !model.isLoading)
                            .frame(width: fitted.width, height: fitted.height)
                            .opacity(isShowingOriginal ? 0 : 1)
                            .allowsHitTesting(mode == .draw && !isShowingOriginal
                                          && !model.isSaving && !model.isLoading)
                    }
                    .frame(width: fitted.width, height: fitted.height)
                    .clipped()
                    .overlay(alignment: .topLeading) {
                        Text(isShowingOriginal ? "ДО" : "ПОСЛЕ")
                            .font(.caption2.bold())
                            .tracking(1)
                            .padding(.horizontal, 9)
                            .padding(.vertical, 5)
                            .background(.black.opacity(0.65), in: Capsule())
                            .padding(8)
                            .allowsHitTesting(false)
                    }
                }
                .frame(width: geometry.size.width, height: geometry.size.height)
            } else {
                RoundedRectangle(cornerRadius: 20)
                    .fill(Color.white.opacity(0.045))
                    .overlay {
                        ProgressView("Загрузка фото…")
                            .tint(.cyan)
                    }
            }
        }
        // Вертикальным снимкам нужно больше высоты, иначе они слишком малы.
        // Рамка не зависит от количества элементов UI под ней.
        .frame(height: isPortraitImage ? 350 : 285)
        .overlay {
            RoundedRectangle(cornerRadius: 20)
                .strokeBorder(Color.white.opacity(0.08))
                .allowsHitTesting(false)
        }
        .accessibilityElement(children: .contain)
    }

    private var isPortraitImage: Bool {
        guard let size = model.originalImage?.size else { return false }
        return size.height > size.width
    }

    /// Аналог UIImageView.contentMode = .scaleAspectFit:
    /// ни портрет, ни пейзаж нельзя растянуть или обрезать.
    private func fittedSize(for image: CGSize, inside available: CGSize) -> CGSize {
        guard image.width > 0, image.height > 0,
              available.width > 0, available.height > 0 else {
            return CGSize(width: 1, height: 1)
        }
        let factor = min(available.width / image.width,
                         available.height / image.height)
        return CGSize(width: image.width * factor,
                      height: image.height * factor)
    }

    // MARK: - Имя исходника / сравнение

    private var compareRow: some View {
        // Вертикальная компоновка предохраняет длинные имена и кнопки
        // от взаимного сжатия на экранах iPhone SE.
        VStack(alignment: .leading, spacing: 9) {
            HStack(spacing: 8) {
                Image(systemName: "photo")
                    .foregroundColor(.cyan)
                VStack(alignment: .leading, spacing: 2) {
                    Text(model.sourceName)
                        .font(.subheadline.weight(.medium))
                        .lineLimit(1)
                    if let image = model.originalImage {
                        Text("\(Int(image.size.width)) × \(Int(image.size.height)) px")
                            .font(.caption2)
                            .foregroundColor(.white.opacity(0.6))
                    }
                }
                Spacer(minLength: 0)
                if model.isLoading { ProgressView().tint(.cyan) }
            }
            // Простой warning сохраняет контроль над UI: не показываем Alert
            // на каждое движение Slider, если устройство не смогло отрендерить фильтр.
            if model.previewError {
                Label("Не удалось обновить предпросмотр. Сбросьте фильтры.",
                      systemImage: "exclamationmark.triangle.fill")
                    .font(.caption)
                    .foregroundColor(.yellow)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Button {
                isShowingOriginal.toggle()
            } label: {
                Label(isShowingOriginal ? "Показать результат" : "Сравнить с оригиналом",
                      systemImage: "square.on.square")
                    .font(.subheadline.weight(.medium))
                    .frame(maxWidth: .infinity)
                    .frame(minHeight: 44) // Подсказка «до/после» всегда доступна пальцем.
                    .background(Color.white.opacity(0.1), in: RoundedRectangle(cornerRadius: 12))
            }
            .disabled(model.isLoading || model.isSaving || model.originalImage == nil)
            .buttonStyle(.plain)
        }
    }

    // MARK: - Подвал

    private var footer: some View {
        VStack(alignment: .leading, spacing: 5) {
            Text("Assignment #4 · The Chroma")
                .font(.caption.weight(.semibold))
            Text("Обработка происходит на устройстве. Интернет и сервер не нужны.")
                .font(.caption2)
                .foregroundColor(.white.opacity(0.6))
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.vertical, 12)
    }
}

// MARK: - Единое оформление двух верхних кнопок

/// Вынесено в ViewModifier, чтобы picker и экспорт имели равную высоту.
/// lineLimit и minimumScaleFactor — защита подписи на узком дисплее.
private struct ActionLabelStyle: ViewModifier {
    let foreground: Color
    let background: Color

    func body(content: Content) -> some View {
        content
            .font(.subheadline.weight(.semibold))
            .lineLimit(1)
            .minimumScaleFactor(0.75)
            .padding(.horizontal, 7)
            .frame(height: 48)
            .foregroundColor(foreground)
            .background(background, in: RoundedRectangle(cornerRadius: 14))
    }
}
