import SwiftUI

// [UI-NAV-2] Единственная точка входа приложения.
// Xcode запускает indivApp -> ContentView -> RootView -> вкладки FindIt.
// Важно: @main должен присутствовать ОДИН раз во всём target.
@main
struct indivApp: App {
    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
