import Foundation
import Combine

// MARK: - ЛАБА 6 / 7. Политика offline-first для каталога
/// Сначала читаем Core Data; после ПОЛНОЙ загрузки API атомарно обновляем базу.
@MainActor
final class CatalogViewModel: ObservableObject {
    @Published private(set) var items: [PokemonSummary] = []
    @Published private(set) var isLoading = false
    @Published private(set) var errorMessage: String?
    @Published private(set) var lastUpdated: Date?

    private let api: any PokemonAPIProviding
    private let storage: Result<PokemonCoreDataStore, Error>
    private var didStartLoading = false

    init(
        api: any PokemonAPIProviding = PokemonAPI(),
        storage: Result<PokemonCoreDataStore, Error>? = nil
    ) {
        self.api = api
        self.storage = storage ?? PokemonCoreDataStore.shared
        // ЛАБА 6: данные из SQLite видны ДО попытки сетевого запроса.
        do {
            if let saved = try self.storage.get().loadCatalog() {
                items = saved.items
                lastUpdated = saved.updatedAt
            }
        } catch {
            errorMessage = "Ошибка Core Data: \(error.localizedDescription)"
        }
    }

    /// .task экрана вызывает этот метод при первом появлении, не при каждом обновлении UI.
    func loadIfNeeded() async {
        guard !didStartLoading else { return }
        await reload()
    }

    /// Получение актуального каталога. В PokéAPI limit/offset позволяют читать страницы.
    /// Обычно весь каталог помещается в первый запрос; цикл поддерживает рост базы API.
    func reload() async {
        guard !isLoading else { return }
        didStartLoading = true // Начальная и ручная загрузки не должны запускаться дважды.
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }

        do {
            let pageSize = 2000
            let maximumCatalogSize = 100_000 // ЛАБА 6 / 18: защита от ошибочного count.
            var offset = 0
            var loaded: [PokemonSummary] = []
            var expectedCount: Int?

            while true {
                try Task.checkCancellation()
                let page = try await api.fetchPage(offset: offset, limit: pageSize)
                guard !page.results.isEmpty else { throw PokemonAPIError.emptyPage }
                guard page.count > 0, page.count <= maximumCatalogSize,
                      page.results.count <= pageSize,
                      page.results.allSatisfy({ $0.isValidAPIResource }) else {
                    throw PokemonAPIError.incompleteCatalog
                }
                if let expectedCount, page.count != expectedCount {
                    throw PokemonAPIError.incompleteCatalog
                }
                expectedCount = page.count
                loaded.append(contentsOf: page.results)
                guard loaded.count <= page.count else { throw PokemonAPIError.incompleteCatalog }
                offset += page.results.count
                if page.next == nil { break }
                // Если сервер обещает продолжение после достижения count — это сбой API.
                guard offset < page.count else { throw PokemonAPIError.incompleteCatalog }
            }

            try Task.checkCancellation()
            // ЛАБА 6: пока не получены ВСЕ страницы, ни одной записи в SQLite нет.
            // Дубли URL и идентификаторов считаем ошибкой API, а не молча скрываем.
            // Иначе возможна неконсистентная Core Data и неверные миниатюры.
            let identifiers = loaded.compactMap(\.number)
            guard let expectedCount, loaded.count == expectedCount,
                  Set(loaded.map(\.id)).count == expectedCount,
                  Set(identifiers).count == expectedCount else {
                throw PokemonAPIError.incompleteCatalog
            }
            let snapshot = CatalogSnapshot(updatedAt: Date(), items: loaded)
            try storage.get().saveCatalog(snapshot)
            // Меняем UI только после успешного сохранения Core Data.
            items = snapshot.items
            lastUpdated = snapshot.updatedAt
        } catch is CancellationError {
            // ЛАБА 6: после переключения вкладок .task запустится снова.
            // Не считаем отменённую первоначальную попытку завершённой загрузкой.
            didStartLoading = false
        } catch {
            // URLSession может обозначить отмену как URLError.cancelled.
            if Task.isCancelled || (error as? URLError)?.code == .cancelled {
                didStartLoading = false
                return
            }
            // При сетевой ошибке / сбое Core Data оставляем прежние данные и дату.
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
