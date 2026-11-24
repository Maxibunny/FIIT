import SwiftUI

/// Избранное хранится между запусками и открывает те же экраны деталей.
struct FavoritesView: View {
    @EnvironmentObject private var favorites: FavoritesStore
    @EnvironmentObject private var network: NetworkMonitor
    @State private var searchText = ""

    // Избранное — локальный список; поиск работает даже в авиарежиме.
    private var visibleItems: [PokemonSummary] {
        favorites.items
            .filter { searchText.isEmpty || $0.name.localizedStandardContains(searchText) ||
                ($0.number.map { String($0).contains(searchText) } ?? false) }
            .sorted { ($0.number ?? Int.max) < ($1.number ?? Int.max) }
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                if network.status == .offline {
                    NetworkBanner()
                }
                if favorites.items.isEmpty {
                    EmptyStateView(
                        symbol: "star",
                        title: "Здесь пока пусто",
                        message: "Откройте любого покемона и нажмите звёздочку, чтобы сохранить его здесь."
                    )
                } else {
                    List {
                        if visibleItems.isEmpty {
                            Text("В избранном ничего не найдено.")
                                .foregroundStyle(.secondary)
                        } else {
                            ForEach(visibleItems) { pokemon in
                                // Открываем ту же карточку, что и из каталога.
                                NavigationLink(value: pokemon) {
                                    PokemonRow(pokemon: pokemon)
                                }
                            }
                        }
                    }
                    .listStyle(.insetGrouped)
                }
            }
            .navigationTitle("Избранное")
            .navigationDestination(for: PokemonSummary.self) { pokemon in
                PokemonDetailView(summary: pokemon)
            }
            .searchable(text: $searchText, prompt: "Поиск в избранном")
        }
    }
}
