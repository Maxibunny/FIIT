import Foundation
import Combine

/// Избранное — отдельная пользовательская настройка; сохраняем его в UserDefaults.
/// Каталог и карточки при этом сохраняются в JSON через PokemonCache.
@MainActor
final class FavoritesStore: ObservableObject {
    @Published private(set) var items: [PokemonSummary] = []

    private let key = "favorite-pokemon-v1"

    init() {
        if let data = UserDefaults.standard.data(forKey: key),
           let savedItems = try? JSONDecoder().decode([PokemonSummary].self, from: data) {
            items = savedItems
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
