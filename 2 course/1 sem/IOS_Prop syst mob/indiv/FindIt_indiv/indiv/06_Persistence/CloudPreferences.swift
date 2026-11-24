// CloudPreferences.swift
// Назначение: Необязательный iCloud KVS (отключён без capability).
// Критерии индивидуального задания: [CLOUD-5].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: ProfileScreen использует локальное сохранение; iCloud KVS включается только при entitlement и флаге компиляции.

import Foundation
import Combine

// MARK: - [CLOUD-5] Optional iCloud Key-Value Storage
// IMPORTANT: App builds and runs without iCloud entitlements by default.
// To use Apple Cloud Services after configuring Signing & Capabilities, add
// Swift Active Compilation Condition FINDIT_ENABLE_ICLOUD to both configurations.
// Never instantiate NSUbiquitousKeyValueStore without the corresponding entitlement.
@MainActor final class CloudPreferences: ObservableObject {
    @Published private(set) var receivedExternalChange = false
    private let nameKey = "findit.profile.name"
#if FINDIT_ENABLE_ICLOUD
    private let cloud = NSUbiquitousKeyValueStore.default
    private var observer: NSObjectProtocol?
    var isCloudConfigured: Bool { true }
    init() {
        observer = NotificationCenter.default.addObserver(
            forName: NSUbiquitousKeyValueStore.didChangeExternallyNotification,
            object: cloud,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor [weak self] in self?.receivedExternalChange = true }
        }
    }
    func syncName(_ name: String) {
        UserDefaults.standard.set(name, forKey: nameKey)
        cloud.set(name, forKey: nameKey)
        cloud.synchronize()
    }
    func readName() -> String? {
        if let remote = cloud.string(forKey: nameKey), !remote.isEmpty {
            UserDefaults.standard.set(remote, forKey: nameKey)
            return remote
        }
        return UserDefaults.standard.string(forKey: nameKey)
    }
    deinit { if let observer { NotificationCenter.default.removeObserver(observer) } }
#else
    // [CLOUD-5] By default the app never touches KVS, avoiding the entitlement error.
    var isCloudConfigured: Bool { false }
    func syncName(_ name: String) { UserDefaults.standard.set(name, forKey: nameKey) }
    func readName() -> String? { UserDefaults.standard.string(forKey: nameKey) }
#endif
}
