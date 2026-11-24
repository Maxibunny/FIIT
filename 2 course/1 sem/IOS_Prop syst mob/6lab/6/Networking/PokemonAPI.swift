import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking // Только для автономной типовой проверки Linux; iOS имеет URLSession в Foundation.
#endif

/// Ошибки сетевого слоя. LocalizedError делает их понятными пользователю.
enum PokemonAPIError: LocalizedError {
    case invalidAddress
    case unexpectedResponse
    case httpStatus(Int)
    case emptyPage
    case incompleteCatalog

    var errorDescription: String? {
        switch self {
        case .invalidAddress:
            return "Не удалось сформировать адрес запроса."
        case .unexpectedResponse:
            return "Сервер вернул ответ неизвестного формата."
        case .httpStatus(let code):
            return "Ошибка сервера PokéAPI: HTTP \(code)."
        case .emptyPage:
            return "Сервер вернул пустую страницу каталога."
        case .incompleteCatalog:
            return "Каталог загружен не полностью. Старые данные сохранены."
        }
    }
}

// MARK: - ЛАБА 6 / 6. Протокол для проверки сбоев сети без реального интернета
// В тестах подставляем API-заглушку и убеждаемся, что Core Data не перезаписывается.
protocol PokemonAPIProviding {
    func fetchPage(offset: Int, limit: Int) async throws -> PokemonPage
    func fetchDetails(number: Int) async throws -> PokemonDetails
}

/// Отдельный сервис для общения с REST API. Не содержит кода интерфейса.
struct PokemonAPI: PokemonAPIProviding {
    // Используем HTTPS. API бесплатное и не требует регистрации или ключа.
    private let baseURL = "https://pokeapi.co/api/v2"

    /// Один URLSession на каталог и карточки: не создаём новое соединение на каждый экран.
    /// Тайм-аут ограничивает ожидание при плохом интернете.
    private static let sharedSession: URLSession = {
        let configuration = URLSessionConfiguration.default
        configuration.timeoutIntervalForRequest = 15
        configuration.timeoutIntervalForResource = 30
        #if !canImport(FoundationNetworking)
        configuration.waitsForConnectivity = false // На iOS немедленно сообщаем о недоступной сети.
        #endif
        return URLSession(configuration: configuration)
    }()

    // В тестах можно передать URLSession с локальным URLProtocol, без интернета.
    private let overrideSession: URLSession?
    init(session: URLSession? = nil) { self.overrideSession = session }

    /// Загружает одну страницу каталога. Параметры limit/offset стандартны для PokéAPI.
    func fetchPage(offset: Int, limit: Int) async throws -> PokemonPage {
        guard var components = URLComponents(string: "\(baseURL)/pokemon/") else {
            throw PokemonAPIError.invalidAddress
        }
        components.queryItems = [
            URLQueryItem(name: "offset", value: String(offset)),
            URLQueryItem(name: "limit", value: String(limit))
        ]
        guard let url = components.url else { throw PokemonAPIError.invalidAddress }
        return try await request(url, as: PokemonPage.self)
    }

    /// Загружает подробные сведения об одном покемоне по его числовому ID.
    func fetchDetails(number: Int) async throws -> PokemonDetails {
        guard number > 0,
              let url = URL(string: "\(baseURL)/pokemon/\(number)/") else {
            throw PokemonAPIError.invalidAddress
        }
        return try await request(url, as: PokemonDetails.self)
    }

    /// Общая часть GET-запросов: отправка → проверка HTTP → JSONDecoder.
    private func request<T: Decodable>(_ url: URL, as type: T.Type) async throws -> T {
        var request = URLRequest(url: url)
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.cachePolicy = .reloadIgnoringLocalCacheData

        // await НЕ блокирует главный поток: пока идёт загрузка, экран остаётся отзывчивым.
        let (data, response) = try await (overrideSession ?? Self.sharedSession).data(for: request)
        try Task.checkCancellation()

        guard let http = response as? HTTPURLResponse else {
            throw PokemonAPIError.unexpectedResponse
        }
        guard (200...299).contains(http.statusCode) else {
            throw PokemonAPIError.httpStatus(http.statusCode)
        }

        // Стратегия по умолчанию + явные CodingKeys у моделей — предсказуемое декодирование.
        return try JSONDecoder().decode(T.self, from: data)
    }
}

/// Сводит разнородные ошибки к краткому сообщению для интерфейса.
enum NetworkErrorText {
    static func describe(_ error: Error) -> String {
        if let urlError = error as? URLError {
            switch urlError.code {
            case .notConnectedToInternet, .networkConnectionLost, .dataNotAllowed:
                return "Нет доступа к интернету. Подключитесь к сети и повторите попытку."
            case .timedOut:
                return "Сервер отвечает слишком долго. Повторите попытку."
            case .cannotFindHost, .cannotConnectToHost, .dnsLookupFailed:
                return "Не удалось подключиться к PokéAPI. Проверьте соединение."
            default:
                return "Ошибка сети: \(urlError.localizedDescription)"
            }
        }
        return error.localizedDescription
    }
}
