import Foundation
import Combine

// MARK: - ЛАБА 6 / 8. Offline-first для карточки покемона
/// Полная карточка декодируется из Core Data и обновляется только по успешному API.
@MainActor
final class PokemonDetailViewModel: ObservableObject {
    @Published private(set) var details: PokemonDetails?
    @Published private(set) var isLoading = false
    @Published private(set) var errorMessage: String?
    @Published private(set) var isFromCache = false

    private let summary: PokemonSummary
    private let api: any PokemonAPIProviding
    private let storage: Result<PokemonCoreDataStore, Error>
    private var didStartLoading = false

    init(
        summary: PokemonSummary,
        api: any PokemonAPIProviding = PokemonAPI(),
        storage: Result<PokemonCoreDataStore, Error>? = nil
    ) {
        self.summary = summary
        self.api = api
        self.storage = storage ?? PokemonCoreDataStore.shared
        // ЛАБА 6: полные характеристики доступны и при отключённом интернете.
        do {
            if let number = summary.number,
               let saved = try self.storage.get().loadDetails(number: number) {
                if saved.name == summary.name {
                    details = saved
                    isFromCache = true
                } else {
                    // Не показываем чужую карточку из повреждённой/старой базы.
                    errorMessage = "Сохранённая карточка не соответствует выбранному покемону."
                }
            }
        } catch {
            errorMessage = "Ошибка Core Data: \(error.localizedDescription)"
        }
    }

    func loadIfNeeded() async {
        guard !didStartLoading else { return }
        await reload()
    }

    func reload() async {
        guard !isLoading else { return }
        didStartLoading = true // Ручное обновление тоже учитываем как первую попытку.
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
            // ЛАБА 6: неправильный ID в ответе не должен подменить карточку.
            guard fetched.id == number, fetched.name == summary.name else {
                throw PokemonAPIError.unexpectedResponse
            }
            // Сначала пишем новую карточку в Core Data и лишь затем заменяем UI.
            try storage.get().saveDetails(fetched)
            details = fetched
            isFromCache = false
        } catch is CancellationError {
            // Повторное открытие карточки после отмены может повторить запрос.
            didStartLoading = false
        } catch {
            if Task.isCancelled || (error as? URLError)?.code == .cancelled {
                didStartLoading = false
                return
            }
            // Уже загруженные текстовые данные остаются доступны даже офлайн.
            errorMessage = NetworkErrorText.describe(error)
        }
    }
}
