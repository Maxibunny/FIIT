// [UI-NAV-2] Точка подключения FindIt к обычному iOS-проекту SwiftUI.
// Создаёт единое состояние и передаёт его всем экранам через environmentObject.
import SwiftUI

struct ContentView: View {
    @StateObject private var store = DataStore()

    var body: some View {
        RootView()
            .environmentObject(store)
            .tint(FindItTheme.teal)
    }
}
