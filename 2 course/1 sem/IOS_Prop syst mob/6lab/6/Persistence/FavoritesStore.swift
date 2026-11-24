import Foundation
import Combine

/// Избранное — отдельная пользовательская настройка; сохраняем его в UserDefaults.
/// ЛАБА 6: каталог и карточки теперь хранятся в Core Data, избранное не меняем.
@MainActor
final class FavoritesStore: ObservableObject {
    @Published private(set) var items: [PokemonSummary] = []

    private let key = "favorite-pokemon-v1"

    init() {
        if let data = UserDefaults.standard.data(forKey: key),
           let savedItems = try? JSONDecoder().decode([PokemonSummary].self, from: data) {
            // Удаляем устаревшие, повторяющиеся и некорректные ссылки из старых настроек.
            var seen = Set<String>()
            items = savedItems.filter { $0.isValidAPIResource && seen.insert($0.id).inserted }
        }
    }

    func contains(_ pokemon: PokemonSummary) -> Bool {
        items.contains { $0.id == pokemon.id }
    }

    func toggle(_ pokemon: PokemonSummary) {
        if contains(pokemon) {
            items.removeAll { $0.id == pokemon.id }
        } else {
            items.append(pokemon)
        }
        // Изменение @Published автоматически обновляет все экраны со звёздочками.
        if let encoded = try? JSONEncoder().encode(items) {
            UserDefaults.standard.set(encoded, forKey: key)
        }
    }
}
