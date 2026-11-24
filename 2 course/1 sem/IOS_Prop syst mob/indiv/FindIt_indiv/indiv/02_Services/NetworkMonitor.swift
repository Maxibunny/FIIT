// NetworkMonitor.swift
// Назначение: Мониторинг подключения (не проверяет сервер).
// Критерии индивидуального задания: [NET-UX-4].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: NWPathMonitor следит за доступностью сети; DataStore слушает isConnected. Это не health-check сервера.

import Foundation
import Combine
import Network

// [NET-UX-4] Отслеживание связи через NWPathMonitor (не проверка доступности сервера).

@MainActor final class NetworkMonitor: ObservableObject {
    @Published private(set) var isConnected = false
    private let monitor = NWPathMonitor()
    init() {
        monitor.pathUpdateHandler = { [weak self] path in
            Task { @MainActor [weak self] in self?.isConnected = path.status == .satisfied }
        }
        monitor.start(queue: DispatchQueue(label: "findit.reachability"))
    }
    deinit { monitor.cancel() }
}
