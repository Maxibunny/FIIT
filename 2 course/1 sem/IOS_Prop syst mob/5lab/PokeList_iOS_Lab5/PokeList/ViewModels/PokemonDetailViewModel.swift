import Foundation
import Combine

/// Состояние экрана деталей: кеш, повторная загрузка и сообщение об ошибке.
@MainActor
final class PokemonDetailViewModel: ObservableObject {
    @Published private(set) var details: PokemonDetails?
    @Published private(set) var isLoading = false
    @Published private(set) var errorMessage: String?
    @Published private(set) var isFromCache = false

    private let summary: PokemonSummary
    private let api = PokemonAPI()
    private let cache = PokemonCache.shared
    private var didStartLoading = false

    init(summary: PokemonSummary) {
        self.summary = summary
        // Если пользователь уже открывал покемона, покажем сведения мгновенно.
        if let number = summary.number, let saved = cache.loadDetails(number: number) {
            details = saved
            isFromCache = true
        }
    }

    func loadIfNeeded() async {
        guard !didStartLoading else { return }
        didStartLoading = true
        await reload()
    }

    func reload() async {
        guard !isLoading else { return }
        guard let number = summary.number else {
            errorMessage = "Не удалось прочитать номер покемона из адреса API."
            return
        }
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }

        do {
            let fetched = try await api.fetchDetails(number: number)
            try Task.checkCancellation()
            details = fetched
            isFromCache = false
            cache.saveDetails(fetched)
        } catch is CancellationError {
            // Отмена сетевого запроса при уходе со страницы не считается ошибкой.
        } catch {
            // Уже загруженные текстовые данные остаются доступны даже офлайн.
            errorMessage = NetworkErrorText.describe(error)
        }
    }
}
