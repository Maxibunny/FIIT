import Foundation
import Combine

/// ViewModel управляет состоянием каталога и не знает, как выглядит экран SwiftUI.
@MainActor
final class CatalogViewModel: ObservableObject {
    @Published private(set) var items: [PokemonSummary] = []
    @Published private(set) var isLoading = false
    @Published private(set) var errorMessage: String?
    @Published private(set) var lastUpdated: Date?

    private let api = PokemonAPI()
    private let cache = PokemonCache.shared
    private var didStartLoading = false

    init() {
        // Кеш подставляется сразу: ранее открытый список показывается и без интернета.
        if let saved = cache.loadCatalog() {
            items = saved.items
            lastUpdated = saved.updatedAt
        }
    }

    /// .task экрана вызывает этот метод при первом появлении, не при каждом обновлении UI.
    func loadIfNeeded() async {
        guard !didStartLoading else { return }
        didStartLoading = true
        await reload()
    }

    /// Получение актуального каталога. В PokéAPI limit/offset позволяют читать страницы.
    /// Обычно весь каталог помещается в первый запрос; цикл поддерживает рост базы API.
    func reload() async {
        guard !isLoading else { return }
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }

        do {
            let pageSize = 2000
            var offset = 0
            var loaded: [PokemonSummary] = []

            while true {
                try Task.checkCancellation()
                let page = try await api.fetchPage(offset: offset, limit: pageSize)
                guard !page.results.isEmpty else { throw PokemonAPIError.emptyPage }
                loaded.append(contentsOf: page.results)
                offset += page.results.count
                if page.next == nil { break }
            }

            try Task.checkCancellation()
            // Уникализируем объекты по API URL, а не по отображаемому имени.
            var visited = Set<String>()
            items = loaded.filter { visited.insert($0.id).inserted }
            let snapshot = CatalogSnapshot(updatedAt: Date(), items: items)
            lastUpdated = snapshot.updatedAt
            cache.saveCatalog(snapshot)
        } catch is CancellationError {
            // Когда пользователь покидает экран, не показываем ошибку отменённой задачи.
        } catch {
            // При сбое НЕ очищаем старый список: пользователь видит кеш + сообщение.
            errorMessage = NetworkErrorText.describe(error)
        }
    }

    /// Поиск работает по ВСЕМ именам загруженного каталога и по номеру.
    /// ПокéAPI не предоставляет универсальный полнотекстовый endpoint поиска.
    func filteredItems(searchText: String, sort: CatalogSort) -> [PokemonSummary] {
        let trimmed = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        let matches = items.filter { pokemon in
            trimmed.isEmpty || pokemon.name.localizedStandardContains(trimmed) ||
            (pokemon.number.map { String($0).contains(trimmed) } ?? false)
        }
        switch sort {
        case .number:
            return matches.sorted { ($0.number ?? Int.max) < ($1.number ?? Int.max) }
        case .name:
            return matches.sorted { $0.name.localizedStandardCompare($1.name) == .orderedAscending }
        }
    }
}

/// Пользователь может изменить способ сортировки списка.
enum CatalogSort: String, CaseIterable, Identifiable {
    case number
    case name

    var id: String { rawValue }
    var title: String {
        switch self {
        case .number: return "По номеру"
        case .name: return "По имени"
        }
    }
}
