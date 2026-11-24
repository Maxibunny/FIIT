import CoreData
import Foundation

// MARK: - ЛАБА 6. Core Data без .xcdatamodeld
// Модель строится в коде, поэтому файлы можно перенести в ЛЮБОЙ пустой SwiftUI-проект.
// Три сущности: каталог, сохранённые карточки, дата последнего успешного обновления.

@MainActor
final class PokemonCoreDataStore {
    // Не завершаем приложение при ошибке SQLite: ошибку покажет ViewModel.
    static let shared: Result<PokemonCoreDataStore, Error> = Result {
        try PokemonCoreDataStore()
    }

    private let container: NSPersistentContainer
    private var context: NSManagedObjectContext { container.viewContext }

    private enum Entity {
        static let pokemon = "CachedPokemonEntity"
        static let detail = "CachedPokemonDetailEntity"
        static let metadata = "CatalogMetadataEntity"
    }

    enum StoreError: LocalizedError {
        case invalidCatalog
        case invalidDetails
        case invalidStore

        var errorDescription: String? {
            switch self {
            case .invalidCatalog:
                return "Некорректный каталог: предыдущие данные сохранены."
            case .invalidDetails:
                return "Некорректная карточка: предыдущие сведения сохранены."
            case .invalidStore:
                return "Не удалось прочитать сохранённые данные Core Data."
            }
        }
    }

    // SQLite в Application Support сохраняет данные между запусками.
    // inMemory и persistentStoreURL нужны для тестирования, без изменения пользовательской базы.
    init(inMemory: Bool = false, persistentStoreURL: URL? = nil) throws {
        let storeURL: URL
        if let persistentStoreURL {
            storeURL = persistentStoreURL
        } else {
            let support = FileManager.default.urls(
                for: .applicationSupportDirectory, in: .userDomainMask
            )[0]
            let folder = support.appendingPathComponent("PokeListLab6", isDirectory: true)
            if !inMemory {
                try FileManager.default.createDirectory(
                    at: folder, withIntermediateDirectories: true
                )
            }
            storeURL = folder.appendingPathComponent("Pokemon.sqlite")
        }
        if !inMemory {
            try FileManager.default.createDirectory(
                at: storeURL.deletingLastPathComponent(), withIntermediateDirectories: true
            )
        }

        let persistentContainer = NSPersistentContainer(
            name: "PokeListLab6", managedObjectModel: Self.makeModel()
        )
        let description = NSPersistentStoreDescription(url: storeURL)
        description.type = inMemory ? NSInMemoryStoreType : NSSQLiteStoreType
        description.shouldAddStoreAsynchronously = false
        description.shouldMigrateStoreAutomatically = true
        description.shouldInferMappingModelAutomatically = true
        persistentContainer.persistentStoreDescriptions = [description]

        var storeError: Error?
        persistentContainer.loadPersistentStores { _, error in
            storeError = error
        }
        if let storeError { throw storeError }
        persistentContainer.viewContext.mergePolicy = NSMergeByPropertyObjectTrumpMergePolicy
        persistentContainer.viewContext.undoManager = nil
        container = persistentContainer
    }

    // MARK: - Программная схема Core Data
    // Никаких галочек Use Core Data или ручного создания xcdatamodeld в Xcode не нужно.

    private static func makeModel() -> NSManagedObjectModel {
        func attribute(_ name: String, _ type: NSAttributeType) -> NSAttributeDescription {
            let a = NSAttributeDescription()
            a.name = name
            a.attributeType = type
            a.isOptional = false
            return a
        }
        func entity(_ name: String, _ attributes: [NSAttributeDescription]) -> NSEntityDescription {
            let e = NSEntityDescription()
            e.name = name
            e.managedObjectClassName = NSStringFromClass(NSManagedObject.self)
            e.properties = attributes
            return e
        }
        let model = NSManagedObjectModel()
        model.entities = [
            entity(Entity.pokemon, [
                attribute("url", .stringAttributeType),
                attribute("name", .stringAttributeType),
                attribute("sortOrder", .integer32AttributeType)
            ]),
            entity(Entity.detail, [
                attribute("pokemonID", .integer64AttributeType),
                attribute("json", .binaryDataAttributeType),
                attribute("updatedAt", .dateAttributeType)
            ]),
            entity(Entity.metadata, [
                attribute("key", .stringAttributeType),
                attribute("updatedAt", .dateAttributeType)
            ])
        ]
        return model
    }

    private func request(_ name: String) -> NSFetchRequest<NSManagedObject> {
        NSFetchRequest<NSManagedObject>(entityName: name)
    }

    private func insert(_ name: String) -> NSManagedObject {
        NSEntityDescription.insertNewObject(forEntityName: name, into: context)
    }

    // MARK: - Offline: загрузка каталога из SQLite

    func loadCatalog() throws -> CatalogSnapshot? {
        let fetch = request(Entity.pokemon)
        fetch.sortDescriptors = [NSSortDescriptor(key: "sortOrder", ascending: true)]
        let records = try context.fetch(fetch)
        guard !records.isEmpty else { return nil }

        let dateFetch = request(Entity.metadata)
        dateFetch.predicate = NSPredicate(format: "key == %@", "catalog")
        dateFetch.fetchLimit = 1
        guard let date = try context.fetch(dateFetch).first?.value(forKey: "updatedAt") as? Date else {
            throw StoreError.invalidStore
        }

        let items = records.compactMap { object -> PokemonSummary? in
            guard let name = object.value(forKey: "name") as? String,
                  let url = object.value(forKey: "url") as? String else { return nil }
            return PokemonSummary(name: name, url: url)
        }
        guard items.count == records.count, Self.isValidCatalog(items) else {
            throw StoreError.invalidCatalog
        }
        return CatalogSnapshot(updatedAt: date, items: items)
    }

    // MARK: - Сохранение каталога: одна транзакция после ПОЛНОГО ответа API

    func saveCatalog(_ snapshot: CatalogSnapshot) throws {
        guard Self.isValidCatalog(snapshot.items) else { throw StoreError.invalidCatalog }
        do {
            let old = try context.fetch(request(Entity.pokemon))
            var byURL: [String: NSManagedObject] = [:]
            for record in old {
                guard let url = record.value(forKey: "url") as? String else {
                    context.delete(record)
                    continue
                }
                if byURL[url] == nil { byURL[url] = record }
                else { context.delete(record) } // Удаляем старые дубли.
            }
            for (index, item) in snapshot.items.enumerated() {
                let record = byURL.removeValue(forKey: item.url) ?? insert(Entity.pokemon)
                record.setValue(item.url, forKey: "url")
                record.setValue(item.name, forKey: "name")
                record.setValue(Int32(index), forKey: "sortOrder")
            }
            for obsolete in byURL.values { context.delete(obsolete) }

            let metaFetch = request(Entity.metadata)
            metaFetch.predicate = NSPredicate(format: "key == %@", "catalog")
            let matches = try context.fetch(metaFetch)
            let metadata = matches.first ?? insert(Entity.metadata)
            for duplicate in matches.dropFirst() { context.delete(duplicate) }
            metadata.setValue("catalog", forKey: "key")
            metadata.setValue(snapshot.updatedAt, forKey: "updatedAt")

            // save() — одна SQLite-транзакция. При ошибке старые данные не заменяются.
            if context.hasChanges { try context.save() }
        } catch {
            context.rollback()
            throw error
        }
    }

    private static func isValidCatalog(_ items: [PokemonSummary]) -> Bool {
        guard !items.isEmpty, items.count <= Int(Int32.max),
              items.allSatisfy(\.isValidAPIResource) else { return false }
        return Set(items.map(\.url)).count == items.count &&
               Set(items.compactMap(\.number)).count == items.count
    }

    // MARK: - Подробная карточка: сохраняется при успешном открытии

    func loadDetails(number: Int) throws -> PokemonDetails? {
        guard number > 0 else { return nil }
        let fetch = request(Entity.detail)
        fetch.predicate = NSPredicate(format: "pokemonID == %lld", Int64(number))
        fetch.fetchLimit = 1
        guard let object = try context.fetch(fetch).first else { return nil }
        guard let data = object.value(forKey: "json") as? Data else {
            throw StoreError.invalidStore
        }
        let details = try JSONDecoder().decode(PokemonDetails.self, from: data)
        guard details.id == number, details.isValidForStorage else {
            throw StoreError.invalidDetails
        }
        return details
    }

    func saveDetails(_ details: PokemonDetails) throws {
        guard details.isValidForStorage else { throw StoreError.invalidDetails }
        let data = try JSONEncoder().encode(details)
        do {
            let fetch = request(Entity.detail)
            fetch.predicate = NSPredicate(format: "pokemonID == %lld", Int64(details.id))
            let matches = try context.fetch(fetch)
            let object = matches.first ?? insert(Entity.detail)
            for duplicate in matches.dropFirst() { context.delete(duplicate) }
            object.setValue(Int64(details.id), forKey: "pokemonID")
            object.setValue(data, forKey: "json")
            object.setValue(Date(), forKey: "updatedAt")
            if context.hasChanges { try context.save() }
        } catch {
            context.rollback()
            throw error
        }
    }
}
