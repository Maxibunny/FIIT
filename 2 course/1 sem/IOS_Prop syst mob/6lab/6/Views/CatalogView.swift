import SwiftUI

/// ЛАБА 6: List показывает сохранённые Core Data записи даже без интернета.
struct CatalogView: View {
    // @StateObject сохраняет один ViewModel между перерисовками экрана.
    @StateObject private var model = CatalogViewModel()
    @EnvironmentObject private var network: NetworkMonitor

    // @State хранит выбранную сортировку и поисковую строку только для этого экрана.
    @State private var searchText = ""
    @State private var sort: CatalogSort = .number

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                if network.status == .offline {
                    NetworkBanner()
                }

                if model.items.isEmpty && model.isLoading {
                    ProgressView("Получаем список покемонов…")
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if model.items.isEmpty {
                    EmptyStateView(
                        symbol: "wifi.exclamationmark",
                        title: "Список не загружен",
                        message: model.errorMessage ?? "Для первой загрузки требуется интернет. Затем список будет доступен офлайн.",
                        actionTitle: "Повторить",
                        action: { Task { await model.reload() } }
                    )
                } else {
                    catalogList
                }
            }
            .background(Color(uiColor: .systemGroupedBackground))
            .navigationTitle("Покедекс")
            .navigationDestination(for: PokemonSummary.self) { pokemon in
                PokemonDetailView(summary: pokemon)
            }
            // Поиск отфильтровывает весь скачанный каталог, а не только видимые строки.
            .searchable(text: $searchText, prompt: "Имя или номер покемона")
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Menu {
                        Picker("Сортировка", selection: $sort) {
                            ForEach(CatalogSort.allCases) { option in
                                Text(option.title).tag(option)
                            }
                        }
                    } label: {
                        Label("Сортировка", systemImage: "arrow.up.arrow.down")
                    }
                }
            }
            .task {
                await model.loadIfNeeded()
            }
            // Если первоначальная загрузка сорвалась, повторяем её при восстановлении сети.
            .onChange(of: network.status) { status in
                if status == .online && model.items.isEmpty {
                    Task { await model.reload() }
                }
            }
        }
    }

    private var catalogList: some View {
        // Фильтруем локальные объекты; поиск не отправляет HTTP-запросы.
        let visibleItems = model.filteredItems(searchText: searchText, sort: sort)

        return List {
            Section {
                if let error = model.errorMessage {
                    Label(error, systemImage: "exclamationmark.triangle")
                        .font(.footnote)
                        .foregroundStyle(.orange)
                }
                if model.isLoading {
                    HStack(spacing: 10) {
                        ProgressView()
                        Text("Обновление данных…")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }
                if visibleItems.isEmpty {
                    Text("Ничего не найдено. Попробуйте другое имя или номер.")
                        .foregroundStyle(.secondary)
                        .padding(.vertical, 30)
                        .frame(maxWidth: .infinity)
                } else {
                    // List создаёт строки по мере прокрутки; Core Data не переписывается.
                    ForEach(visibleItems) { pokemon in
                        NavigationLink(value: pokemon) {
                            PokemonRow(pokemon: pokemon)
                        }
                    }
                }
            } header: {
                Text("Покемонов: \(model.items.count) · Найдено: \(visibleItems.count)")
            } footer: {
                if let updatedAt = model.lastUpdated {
                    Text("Последнее обновление: \(updatedAt.formatted(date: .abbreviated, time: .shortened)). Потяните список вниз, чтобы обновить.")
                }
            }
        }
        .listStyle(.insetGrouped)
        // ЛАБА 6: pull-to-refresh пишет Core Data только при полном успехе API.
        .refreshable { await model.reload() }
    }
}
