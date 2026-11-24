// FavoritesStore.swift
// Назначение: ID избранных объявлений в UserDefaults.
// Критерии индивидуального задания: [UI-NEW-2].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: Сердечко в ListingCard → DataStore.toggleFavorite → UserDefaults. Не синхронизируется с сервером.

import Foundation

// [UI-NEW-2] Избранное хранится локально в UserDefaults по UUID объявления.

@MainActor final class FavoritesStore {
    private let key = "findit.favorite.ids" // v3-compatible key
    var ids: Set<UUID> {
        didSet { UserDefaults.standard.set(ids.map(\.uuidString), forKey: key) }
    }
    init() { ids = Set((UserDefaults.standard.stringArray(forKey: key) ?? []).compactMap(UUID.init(uuidString:))) }
    // [UI-NEW-2] Сердечко меняет множество избранных и сохраняет его.
    func toggle(_ id: UUID) { if ids.contains(id) { ids.remove(id) } else { ids.insert(id) } }
    func discard(_ id: UUID) { ids.remove(id) }
}
