// DeviceIdentity.swift
// Назначение: ID устройства и Keychain для авторизации на сервере.
// Критерии индивидуального задания: [DATA-SYNC-4].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: DataStore считывает постоянный ownerID и секрет. ItemAPI передаёт их только в заголовках запросов записи.

import Foundation
import Security

// [DATA-SYNC-4 + NET-UX-4] Device identity for authenticated writes.
// The private token is stored in Keychain and is NEVER sent in public listing JSON.
enum DeviceIdentity {
    static var id: String {
        let defaults = UserDefaults.standard
        if let existing = defaults.string(forKey: "findit.owner.id"), existing != "local-user", UUID(uuidString: existing) != nil {
            _ = saveKeychain(existing, account: "findit.device.owner.id")
            return existing
        }
        // Preserve identity across reinstall when Keychain is retained by iOS.
        if let remembered = readKeychain(account: "findit.device.owner.id"), UUID(uuidString: remembered) != nil {
            defaults.set(remembered, forKey: "findit.owner.id")
            return remembered
        }
        let created = UUID().uuidString
        defaults.set(created, forKey: "findit.owner.id")
        _ = saveKeychain(created, account: "findit.device.owner.id")
        return created
    }
    static var token: String {
        if let existing = readKeychain(account: "findit.device.secret") { return existing }
        let value = UUID().uuidString + UUID().uuidString
        if saveKeychain(value, account: "findit.device.secret") { return value }
        return readKeychain(account: "findit.device.secret") ?? value
        // If Keychain fails entirely, authenticated multi-launch sync is NOT guaranteed.
    }
    private static func query(for account: String) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: "FindIt.Sync", kSecAttrAccount as String: account]
    }
    private static func readKeychain(account: String) -> String? {
        var query = query(for: account)
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: CFTypeRef?
        if SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
           let data = result as? Data { return String(data: data, encoding: .utf8) }
        return nil
    }
    @discardableResult private static func saveKeychain(_ value: String, account: String) -> Bool {
        var insert = query(for: account)
        insert[kSecValueData as String] = Data(value.utf8)
        insert[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        let status = SecItemAdd(insert as CFDictionary, nil)
        return status == errSecSuccess || (status == errSecDuplicateItem && readKeychain(account: account) != nil)
    }
}
