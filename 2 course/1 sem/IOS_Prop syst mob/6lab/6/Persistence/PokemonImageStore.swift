import Foundation
#if canImport(ImageIO)
import ImageIO // ЛАБА 6 / 20: проверяем реальное декодирование PNG/JPEG на iOS.
#endif
#if canImport(FoundationNetworking)
import FoundationNetworking // Для запуска автономных Swift-проверок на Linux; на iOS не используется.
#endif

// MARK: - ЛАБА 6 / 11. Долговременное хранилище изображений
// В Core Data лежат JSON-поля каталога и карточек. PNG/JPEG сохраняем ОТДЕЛЬНО
// в Application Support, иначе большие изображения раздуют SQLite-базу.
// Прокрутка сама по себе не создаёт записи в Core Data.

/// Загрузчик подменяется в тестах, чтобы проверять кеш без настоящей сети.
typealias PokemonImageDownload = @Sendable (URL) async throws -> (Data, URLResponse)

actor PokemonImageStore {
    static let shared = PokemonImageStore()

    private let directory: URL
    private let download: PokemonImageDownload
    private let memory = NSCache<NSString, NSData>()
    private var pending: [String: Task<Data?, Never>] = [:]

    init(
        directory: URL? = nil,
        download: @escaping PokemonImageDownload = { url in
            // Не ждём зависший сервер бесконечно: ошибка оставит старый файл кеша.
            var request = URLRequest(url: url)
            request.timeoutInterval = 20
            return try await URLSession.shared.data(for: request)
        }
    ) {
        let root = FileManager.default.urls(for: .applicationSupportDirectory,
                                            in: .userDomainMask)[0]
        self.directory = directory ?? root.appendingPathComponent("PokeListImages", isDirectory: true)
        self.download = download
        memory.countLimit = 200
        memory.totalCostLimit = 24 * 1024 * 1024
    }

    /// Для видимой строки: RAM -> файл -> HTTPS. Только УСПЕШНЫЙ ответ записывается.
    /// Если строка исчезла при прокрутке, уже начатая загрузка может завершиться
    /// и сохраниться на диск; следующая видимая строка использует этот же файл.
    func imageData(for url: URL) async -> Data? {
        guard url.scheme?.lowercased() == "https" else { return nil }
        let key = Self.key(for: url)
        let cacheKey = key as NSString
        if let data = memory.object(forKey: cacheKey) { return data as Data }

        let file = directory.appendingPathComponent(key + ".img")
        if let data = try? Data(contentsOf: file) {
            if Self.isImage(data) {
                memory.setObject(data as NSData, forKey: cacheKey, cost: data.count)
                return data
            }
            // ЛАБА 6: повреждённый файл удаляем, иначе он блокировал бы
            // повторную загрузку из сети после следующего появления строки.
            try? FileManager.default.removeItem(at: file)
        }

        if let existing = pending[key] { return await existing.value }

        // Отдельная задача НЕ отменяется исчезновением ячейки: быстрое пролистывание
        // не приводит к повторному скачиванию той же картинки при возврате вверх.
        let task = Task<Data?, Never> { [download] in
            do {
                let (data, response) = try await download(url)
                guard let http = response as? HTTPURLResponse,
                      (200...299).contains(http.statusCode),
                      http.url?.scheme?.lowercased() == "https",
                      http.url?.host?.lowercased() == url.host?.lowercased(),
                      Self.isImage(data) else { return nil }
                return data
            } catch {
                return nil // Не заменяем старый файл ошибкой сети/HTTP/формата.
            }
        }
        pending[key] = task
        let result = await task.value
        pending[key] = nil

        if let result {
            memory.setObject(result as NSData, forKey: cacheKey, cost: result.count)
            // Файловая запись атомарная: прерывание не оставляет половину картинки.
            if createDirectoryIfNeeded() {
                try? result.write(to: file, options: .atomic)
            }
        }
        return result
    }

    /// Используем стабильный двухкомпонентный 64-битный хеш URL.
    /// В отличие от String.hashValue он одинаковый после перезапуска приложения.
    private static func key(for url: URL) -> String {
        let bytes = url.absoluteString.utf8
        func fnv64(seed: UInt64) -> UInt64 {
            var value = seed
            for byte in bytes {
                value = (value ^ UInt64(byte)) &* 1_099_511_628_211
            }
            return value
        }
        return String(fnv64(seed: 14_695_981_039_346_656_037), radix: 16)
            + "-" + String(fnv64(seed: 7_809_847_782_465_536_322), radix: 16)
    }

    /// ЛАБА 6 / 20. Проверяем сигнатуру, размер и действительное изображение.
    /// Файл с PNG-заголовком, но обрезанными данными теперь не отравляет кеш.
    private static func isImage(_ data: Data) -> Bool {
        guard data.count >= 16 && data.count <= 8 * 1024 * 1024 else { return false }
        let signatureMatches = data.starts(with: [0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A])
            || data.starts(with: [0xFF, 0xD8, 0xFF])
        guard signatureMatches else { return false }
        #if canImport(ImageIO)
        // ImageIO доступен на iPhone; на Linux изолированные тесты проверяют
        // сигнатуру, а окончательное декодирование подтверждается только в Xcode.
        guard let source = CGImageSourceCreateWithData(data as CFData, nil),
              let image = CGImageSourceCreateImageAtIndex(source, 0, nil),
              image.width > 0, image.height > 0,
              image.width <= 4096, image.height <= 4096,
              image.width * image.height <= 16_000_000 else {
            return false
        }
        #endif
        return true
    }

    private func createDirectoryIfNeeded() -> Bool {
        do {
            try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
            // Скачанные изображения можно восстановить по HTTPS, поэтому не включаем
            // их в iCloud Backup. При этом Application Support не очищается как Caches.
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            var folder = directory
            try? folder.setResourceValues(values)
            return true
        } catch {
            return false // Картинка останется на экране хотя бы в текущем запуске.
        }
    }
}
