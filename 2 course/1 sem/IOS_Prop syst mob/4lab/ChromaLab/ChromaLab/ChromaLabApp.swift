import SwiftUI

// MARK: - Точка входа приложения

/// Система iOS запускает структуру, помеченную @main.
/// Ни Storyboard, ни AppDelegate в этой лабораторной не нужны.
@main
struct ChromaLabApp: App {
    var body: some Scene {
        // WindowGroup создаёт окно приложения после открытия с иконки.
        WindowGroup {
            // ContentView содержит весь экран редактора и создаёт обе модели.
            ContentView()
                // Наша палитра рассчитана на тёмный фон.
                .preferredColorScheme(.dark)
        }
    }
}
