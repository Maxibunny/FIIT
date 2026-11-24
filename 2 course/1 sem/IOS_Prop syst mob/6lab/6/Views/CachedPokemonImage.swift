import SwiftUI
import UIKit

// MARK: - ЛАБА 6 / 12. Отображение миниатюр и больших картинок из одного кеша
/// На видимых строках List выполняется .task. Невидимые строки не требуют UIImage.
/// После нового появления загрузчик сначала проверяет RAM и Application Support.
struct CachedPokemonImage: View {
    let url: URL?
    let placeholderPadding: CGFloat

    @EnvironmentObject private var network: NetworkMonitor
    // UIImage живёт лишь пока нужна строка; байты файла живут между запусками.
    @State private var image: UIImage?
    @State private var imageURL: URL?

    var body: some View {
        Group {
            if let image, imageURL == url {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFit()
            } else {
                Image(systemName: "circle.hexagongrid.fill")
                    .resizable()
                    .scaledToFit()
                    .padding(placeholderPadding)
                    .foregroundStyle(.secondary)
            }
        }
        // ЛАБА 6 / 19. Повторяем неудачную загрузку, когда интернет вернулся,
        // даже если пользователь не прокручивает список. Успешную не перезапрашиваем.
        .task(id: "\(url?.absoluteString ?? "")|\(network.status == .online)") {
            if imageURL != url {
                image = nil
                imageURL = nil
            }
            guard imageURL != url else { return }
            guard let url,
                  let data = await PokemonImageStore.shared.imageData(for: url),
                  !Task.isCancelled,
                  let decoded = UIImage(data: data) else { return }
            image = decoded
            imageURL = url
        }
    }
}
