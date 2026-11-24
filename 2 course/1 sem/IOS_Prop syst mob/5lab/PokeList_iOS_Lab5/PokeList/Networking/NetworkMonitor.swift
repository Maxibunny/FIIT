import Foundation
import Combine
import Network

/// Три состояния нужны, чтобы не объявлять пользователя офлайн до первой проверки.
enum NetworkStatus: Equatable {
    case checking
    case online
    case offline
}

/// Следит за соединением Wi-Fi/сотовой сети через системный NWPathMonitor.
/// ВАЖНО: наличие сетевого маршрута ещё не гарантирует доступность конкретного API.
/// Поэтому фактические ошибки запросов дополнительно обрабатываются в PokemonAPI.
@MainActor
final class NetworkMonitor: ObservableObject {
    @Published private(set) var status: NetworkStatus = .checking

    private let monitor = NWPathMonitor()
    private let queue = DispatchQueue(label: "ru.lab5.pokelist.network-monitor")

    init() {
        // Обработчик вызывается НЕ на главном потоке, поэтому переключаемся на MainActor.
        monitor.pathUpdateHandler = { [weak self] path in
            let newStatus: NetworkStatus = (path.status == .satisfied) ? .online : .offline
            Task { @MainActor [weak self] in
                self?.status = newStatus
            }
        }
        monitor.start(queue: queue)
    }

    deinit {
        // Останавливаем наблюдение, чтобы освободить ресурсы системы.
        monitor.cancel()
    }
}
