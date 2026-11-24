import SwiftUI

/// Точка входа в приложение. Структура с @main запускается системой iOS автоматически.
@main
struct PokeListApp: App {
    // @StateObject создаёт наблюдаемые объекты ОДИН раз на всё время жизни приложения.
    // Так сеть и избранное не сбрасываются при перестроении экранов SwiftUI.
    @StateObject private var networkMonitor = NetworkMonitor()
    @StateObject private var favoritesStore = FavoritesStore()

    var body: some Scene {
        WindowGroup {
            RootView()
                // Через environmentObject оба объекта доступны вложенным экранам.
                .environmentObject(networkMonitor)
                .environmentObject(favoritesStore)
                .tint(Color.accentColor)
        }
    }
}
