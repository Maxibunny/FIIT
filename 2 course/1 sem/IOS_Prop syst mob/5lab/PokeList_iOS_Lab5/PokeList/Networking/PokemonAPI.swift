import Foundation

/// Ошибки сетевого слоя. LocalizedError делает их понятными пользователю.
enum PokemonAPIError: LocalizedError {
    case invalidAddress
    case unexpectedResponse
    case httpStatus(Int)
    case emptyPage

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
        }
    }
}

/// Отдельный сервис для общения с REST API. Не содержит кода интерфейса.
struct PokemonAPI {
    // Используем HTTPS. API бесплатное и не требует регистрации или ключа.
    private let baseURL = "https://pokeapi.co/api/v2"

    /// Конфигурация с тайм-аутом: экран не будет ждать сеть бесконечно.
    private let session: URLSession = {
        let configuration = URLSessionConfiguration.default
        configuration.timeoutIntervalForRequest = 15
        configuration.timeoutIntervalForResource = 30
        configuration.waitsForConnectivity = false
        return URLSession(configuration: configuration)
    }()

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
        let (data, response) = try await session.data(for: request)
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
