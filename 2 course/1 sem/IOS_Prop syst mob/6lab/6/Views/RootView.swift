import SwiftUI

/// Вкладки позволяют отдельно посмотреть каталог и собственное избранное.
struct RootView: View {
    var body: some View {
        // Переключение вкладок не стирает SQLite и файловый кеш картинок.
        TabView {
            CatalogView()
                .tabItem {
                    Label("Покедекс", systemImage: "square.grid.2x2.fill")
                }

            FavoritesView()
                .tabItem {
                    Label("Избранное", systemImage: "star.fill")
                }
        }
    }
}
