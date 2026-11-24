import Foundation

/// Простой файловый кеш с JSON. Не нужны Firebase, Core Data или внешние библиотеки.
/// Сохраняем в Application Support, чтобы iOS не очищала пользовательские данные
/// так же свободно, как временные файлы из Caches.
final class PokemonCache {
    static let shared = PokemonCache()

    private let directory: URL
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()

    private init() {
        let root = FileManager.default.urls(for: .applicationSupportDirectory,
                                            in: .userDomainMask)[0]
        directory = root.appendingPathComponent("PokeList", isDirectory: true)
        try? FileManager.default.createDirectory(at: directory,
                                                 withIntermediateDirectories: true)
    }

    func loadCatalog() -> CatalogSnapshot? {
        read(CatalogSnapshot.self, filename: "catalog.json")
    }

    func saveCatalog(_ snapshot: CatalogSnapshot) {
        write(snapshot, filename: "catalog.json")
    }

    func loadDetails(number: Int) -> PokemonDetails? {
        read(PokemonDetails.self, filename: "pokemon-\(number).json")
    }

    func saveDetails(_ details: PokemonDetails) {
        write(details, filename: "pokemon-\(details.id).json")
    }

    /// Универсальные функции чтения/записи сокращают повторение одинакового кода.
    private func read<T: Decodable>(_ type: T.Type, filename: String) -> T? {
        let url = directory.appendingPathComponent(filename)
        guard let data = try? Data(contentsOf: url) else { return nil }
        return try? decoder.decode(T.self, from: data)
    }

    private func write<T: Encodable>(_ value: T, filename: String) {
        let url = directory.appendingPathComponent(filename)
        guard let data = try? encoder.encode(value) else { return }
        // .atomic записывает сначала временный файл, затем заменяет старый.
        try? data.write(to: url, options: .atomic)
    }
}
