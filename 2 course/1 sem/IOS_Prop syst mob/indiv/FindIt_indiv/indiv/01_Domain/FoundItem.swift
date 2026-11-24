// FoundItem.swift
// Назначение: Модель объявления, фильтры и сортировка.
// Критерии индивидуального задания: [DATA-CORE-4][DATA-SYNC-4][UI-NEW-2].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: Поток: EditorScreen создаёт FoundItem → DataStore.save → Core Data; ItemAPI кодирует ту же модель в JSON.

import Foundation
import CoreLocation

// [DATA-CORE-4 + DATA-SYNC-4] Модель объявления; Codable = единый JSON для Core Data и API.

// Codable keys intentionally match v3 JSON/Core Data records and the Python API.
struct FoundItem: Identifiable, Codable, Equatable {
    var id: UUID = UUID()
    var title: String
    var note: String
    var kind: String
    var lat: Double
    var lon: Double
    var owner: String
    var date: Date = Date()
    var photo: String? = nil
    var resolved: Bool = false
    var dirty: Bool = true
    var ownerID: String? = nil
    var updatedAt: Date? = nil
    var contact: String? = nil
    var demo: Bool? = nil
    var isDemo: Bool { demo == true }
    var contactURL: URL? {
        guard let contact = contact?.trimmingCharacters(in: .whitespacesAndNewlines), !contact.isEmpty else { return nil }
        if contact.range(of: "^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$", options: .regularExpression) != nil {
            return URL(string: "mailto:" + contact)
        }
        let cleaned = contact.filter { $0.isNumber }
        guard (7...15).contains(cleaned.count), contact.allSatisfy({ $0.isNumber || " +()-".contains($0) }) else { return nil }
        return URL(string: "tel:" + (contact.hasPrefix("+") ? "+" : "") + cleaned)
    }

    var coordinate: CLLocationCoordinate2D { CLLocationCoordinate2D(latitude: lat, longitude: lon) }
    var isValidCoordinate: Bool { lat.isFinite && lon.isFinite && (-90...90).contains(lat) && (-180...180).contains(lon) }
    // [DATA-SYNC-4] Защита от неверных полей перед локальной и удалённой записью.
    var isValid: Bool {
        (1...90).contains(title.trimmingCharacters(in: .whitespacesAndNewlines).count) &&
        note.count <= 2000 && ["Потеряно", "Найдено"].contains(kind) &&
        (1...80).contains(owner.trimmingCharacters(in: .whitespacesAndNewlines).count) &&
        (contact?.count ?? 0) <= 120 && isValidCoordinate
    }
    var isLost: Bool { kind == "Потеряно" }
    var readableStatus: String { resolved ? "Закрыто" : kind }
}

enum ListingFilter: String, CaseIterable, Identifiable {
    case all = "Все", lost = "Потеряно", found = "Найдено"
    var id: String { rawValue }
    func includes(_ item: FoundItem) -> Bool { self == .all || item.kind == rawValue }
}

enum ListingSort: String, CaseIterable, Identifiable {
    case newest = "Сначала новые", oldest = "Сначала старые", title = "По названию"
    var id: String { rawValue }
}

// [UI-NEW-2] Поиск/сортировка — чистая функция, удобно тестировать отдельно.
enum ListingSearch {
    static func results(_ items: [FoundItem], query: String, filter: ListingFilter, showResolved: Bool, sort: ListingSort) -> [FoundItem] {
        let text = query.trimmingCharacters(in: .whitespacesAndNewlines)
        let output = items.filter { item in
            filter.includes(item) && (showResolved || !item.resolved) &&
            (text.isEmpty || [item.title, item.note, item.owner].contains(where: { $0.localizedStandardContains(text) }))
        }
        switch sort {
        case .newest: return output.sorted { $0.date > $1.date }
        case .oldest: return output.sorted { $0.date < $1.date }
        case .title: return output.sorted { $0.title.localizedStandardCompare($1.title) == .orderedAscending }
        }
    }
}
