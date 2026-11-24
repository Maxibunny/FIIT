// ItemAPI.swift
// Назначение: REST-клиент, HTTP, URLSessionDelegate и изображения.
// Критерии индивидуального задания: [NET-DEL-4][NET-MEDIA-2][DATA-SYNC-4].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: DataStore.sync вызывает ItemAPI; REST-запросы и фото идут через URLSession с делегатом.

import Foundation

// [NET-DEL-4 + NET-MEDIA-2 + DATA-SYNC-4] URLSession и запросы к REST API.

// [NET-UX-4] Custom URLSession delegate: upload progress, timings and transport errors.
// HTTPS trust checks are left to URLSession's STANDARD verification (not bypassed).
final class FindItSessionDelegate: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask,
                    didSendBodyData bytesSent: Int64, totalBytesSent: Int64, totalBytesExpectedToSend: Int64) {
        guard totalBytesExpectedToSend > 0 else { return }
        NSLog("FindIt upload progress: %d%%", Int(100 * totalBytesSent / totalBytesExpectedToSend))
    }
    func urlSession(_ session: URLSession, task: URLSessionTask, didFinishCollecting metrics: URLSessionTaskMetrics) {
        NSLog("FindIt request completed in %.2fs", metrics.taskInterval.duration)
    }
    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        if let error { NSLog("FindIt URLSession task %@: %@", task.originalRequest?.url?.path ?? "", error.localizedDescription) }
    }
}

enum APIError: LocalizedError {
    case invalidURL, unauthorised, conflict, badResponse(Int), malformedData
    var errorDescription: String? {
        switch self {
        case .invalidURL: "Укажите HTTPS-адрес сервера (для симулятора разрешён localhost)."
        case .unauthorised: "Сервер отклонил права владельца. Проверьте ключ устройства."
        case .conflict: "Объявление изменилось или уже было удалено на сервере."
        case .badResponse(let code): "Сервер вернул ошибку HTTP \(code)."
        case .malformedData: "Ответ сервера имеет неверный формат."
        }
    }
}

struct ItemAPI {
    // [DATA-SYNC-4 + NET-UX-4] All remote operations use one validated base URL and session.
    let baseURL: URL
    let ownerID: String
    let deviceToken: String
    let session: URLSession

    init(address: String, ownerID: String, deviceToken: String) throws {
        let trimmed = address.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let base = URL(string: trimmed), let scheme = base.scheme?.lowercased(),
              ((scheme == "https") || (scheme == "http" && ["localhost", "127.0.0.1", "::1"].contains(base.host ?? ""))),
              base.user == nil, base.password == nil, base.query == nil, base.fragment == nil else { throw APIError.invalidURL }
        baseURL = base; self.ownerID = ownerID; self.deviceToken = deviceToken
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 15
        config.timeoutIntervalForResource = 40
        config.waitsForConnectivity = false
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        session = URLSession(configuration: config, delegate: FindItSessionDelegate(), delegateQueue: nil)
    }
    private func url(_ path: String) -> URL {
        path.split(separator: "/").reduce(baseURL) { $0.appendingPathComponent(String($1)) }
    }
    private func request(_ path: String, method: String = "GET", body: Data? = nil, contentType: String? = nil) -> URLRequest {
        var result = URLRequest(url: url(path))
        result.httpMethod = method
        result.httpBody = body
        result.setValue(ownerID, forHTTPHeaderField: "X-Owner-ID")
        result.setValue(deviceToken, forHTTPHeaderField: "X-Device-Token")
        if let contentType { result.setValue(contentType, forHTTPHeaderField: "Content-Type") }
        return result
    }
    // [NET-UX-4] HTTP-ошибки превращаются в понятные сообщения интерфейса.
    private func perform(_ request: URLRequest, allowed: Set<Int> = [200]) async throws -> Data {
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw APIError.malformedData }
        if http.statusCode == 401 || http.statusCode == 403 { throw APIError.unauthorised }
        if http.statusCode == 409 { throw APIError.conflict }
        guard allowed.contains(http.statusCode) else { throw APIError.badResponse(http.statusCode) }
        return data
    }
    func health() async throws { _ = try await perform(request("health")) }
    func fetch() async throws -> [FoundItem] {
        let data = try await perform(request("listings"))
        return try JSONDecoder().decode([FoundItem].self, from: data)
    }
    // [DATA-SYNC-4] Server tombstones let another device remove deleted records offline-first.
    func fetchDeletedIDs() async throws -> Set<UUID> {
        struct Deletions: Decodable { let ids: [UUID] }
        let data = try await perform(request("deletions"))
        return Set(try JSONDecoder().decode(Deletions.self, from: data).ids)
    }
    func put(_ item: FoundItem) async throws {
        var remote = item
        remote.dirty = false
        _ = try await perform(request("listings/\(item.id.uuidString)", method: "PUT", body: try JSONEncoder().encode(remote), contentType: "application/json"), allowed: [200, 201])
    }
    func delete(_ id: UUID) async throws {
        _ = try await perform(request("listings/\(id.uuidString)", method: "DELETE"), allowed: [200, 204, 404])
    }
    // [NET-MEDIA-2] Upload JPEG отдельно от JSON, чтобы не раздувать Core Data и ответы.
    func uploadPhoto(_ bytes: Data, id: UUID) async throws {
        _ = try await perform(request("media/\(id.uuidString)", method: "PUT", body: bytes, contentType: "image/jpeg"), allowed: [200, 201])
    }
    // [NET-MEDIA-2] Download JPEG по UUID объявления в локальное хранилище.
    func downloadPhoto(id: UUID) async throws -> Data { try await perform(request("media/\(id.uuidString)")) }
}
