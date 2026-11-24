// ItemCoreDataStore.swift
// Назначение: Core Data CRUD, уведомления и программная модель.
// Критерии индивидуального задания: [DATA-CORE-4][DATA-OBS-2].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: DataStore → методы all/upsert/remove; сохранения Core Data рассылают уведомления для обновления ленты.

import Foundation
import CoreData

// [DATA-CORE-4 + DATA-OBS-2] Core Data CRUD и подписка на контекстные уведомления.

// [DATA-CORE-4] Core Data: v3-compatible Record(key: UUID, json: Data), stored on disk.
@MainActor final class ItemCoreDataStore {
    let container = NSPersistentContainer(name: "FindItStore", managedObjectModel: FindItEmbeddedModelFactory.make())
    private(set) var ready = false
    private var didSaveObserver: NSObjectProtocol?
    var onSave: (() -> Void)?

    init() {
        container.viewContext.mergePolicy = NSMergeByPropertyObjectTrumpMergePolicy
        container.viewContext.automaticallyMergesChangesFromParent = true
        // [DATA-OBS-2] Custom Core Data did-save listener refreshes @Published UI state.
        didSaveObserver = NotificationCenter.default.addObserver(forName: .NSManagedObjectContextDidSave, object: container.viewContext, queue: .main) { [weak self] notification in
            Task { @MainActor [weak self] in
                guard let self, notification.object as? NSManagedObjectContext === self.container.viewContext else { return }
                self.onSave?()
            }
        }
    }

    deinit { if let didSaveObserver { NotificationCenter.default.removeObserver(didSaveObserver) } }

    func open() async throws {
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            container.loadPersistentStores { _, error in
                if let error { continuation.resume(throwing: error) }
                else { continuation.resume(returning: ()) }
            }
        }
        ready = true
    }

    private func fetch() throws -> [NSManagedObject] {
        try container.viewContext.fetch(NSFetchRequest<NSManagedObject>(entityName: "Record"))
    }

    // [DATA-CORE-4] Fetch by primary key instead of scanning every record on each upsert.
    private func row(for id: UUID) throws -> NSManagedObject? {
        let request = NSFetchRequest<NSManagedObject>(entityName: "Record")
        request.fetchLimit = 1
        request.predicate = NSPredicate(format: "key == %@", id as NSUUID)
        return try container.viewContext.fetch(request).first
    }

    func all() throws -> [FoundItem] {
        guard ready else { return [] }
        return try fetch().compactMap { row in
            guard let data = row.value(forKey: "json") as? Data,
                  let item = try? JSONDecoder().decode(FoundItem.self, from: data),
                  item.isValidCoordinate else {
                // Keep the corrupt row intact for recovery; do not delete user data silently.
                NSLog("FindIt: skipped unreadable Core Data record %@", String(describing: row.value(forKey: "key")))
                return nil
            }
            return item
        }.sorted { $0.date > $1.date }
    }

    func upsert(_ item: FoundItem) throws {
        guard ready else { throw PersistenceFailure.notReady }
        guard item.isValid else { throw ValidationError.invalidItem }
        let context = container.viewContext
        do {
            let row = try row(for: item.id)
                ?? NSEntityDescription.insertNewObject(forEntityName: "Record", into: context)
            row.setValue(item.id, forKey: "key")
            row.setValue(try JSONEncoder().encode(item), forKey: "json")
            try context.save()
        } catch { context.rollback(); throw error }
    }

    func remove(_ id: UUID) throws {
        guard ready else { throw PersistenceFailure.notReady }
        let context = container.viewContext
        do {
            if let row = try row(for: id) { context.delete(row) }
            if context.hasChanges { try context.save() }
        } catch { context.rollback(); throw error }
    }
}

enum ValidationError: LocalizedError {
    case invalidItem
    var errorDescription: String? { "Проверьте название, описание, тип и точку на карте." }
}

private enum PersistenceFailure: LocalizedError {
    case notReady
    var errorDescription: String? { "Локальная база ещё не загружена." }
}

// MARK: - [DATA-CORE-4] Programmatic Core Data model (no xcdatamodeld needed)
// [DATA-CORE-4] Описание сущности Record(key,json); оставлено совместимым с v3.

// Keep exactly the v3 Record(key,json) schema to preserve existing installations.
private enum FindItEmbeddedModelFactory {
    static func make() -> NSManagedObjectModel {
        let record = NSEntityDescription()
        record.name = "Record"
        record.managedObjectClassName = NSStringFromClass(NSManagedObject.self)
        let key = NSAttributeDescription()
        key.name = "key"; key.attributeType = .UUIDAttributeType; key.isOptional = false
        let json = NSAttributeDescription()
        json.name = "json"; json.attributeType = .binaryDataAttributeType; json.isOptional = false
        record.properties = [key, json]
        record.uniquenessConstraints = [["key"]]
        let model = NSManagedObjectModel()
        model.entities = [record]
        return model
    }
}
