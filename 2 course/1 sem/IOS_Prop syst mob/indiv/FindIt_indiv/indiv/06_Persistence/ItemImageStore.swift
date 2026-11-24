// ItemImageStore.swift
// Назначение: JPEG-файлы, уменьшение изображений, NSCache.
// Критерии индивидуального задания: [MEDIA-LOCAL-4][MEDIA-OPT-6].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: EditorScreen → DataStore.storePhoto → JPEG на диске; CachedItemImage → DataStore.photo → ImageIO + NSCache.

import Foundation
import UIKit
import ImageIO

// [MEDIA-LOCAL-4 + MEDIA-OPT-6] JPEG-файлы, миниатюры, NSCache, удаление неиспользуемого.

// [MEDIA-LOCAL-4 + MEDIA-OPT-6] Photos are files in Application Support, not Core Data blobs.
// Images are downsampled and re-encoded, removing EXIF and saving RAM/disk space.
@MainActor final class ItemImageStore {
    private let root: URL
    // [MEDIA-OPT-6] Automatic memory-pressure eviction plus a 40-MB cache budget.
    private let cache: NSCache<NSString, UIImage> = {
        let c = NSCache<NSString, UIImage>(); c.totalCostLimit = 40 * 1024 * 1024; c.countLimit = 100; return c
    }()
    init() {
        root = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Photos", isDirectory: true)
        try? FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
    }
    private func valid(_ name: String) -> Bool {
        !name.isEmpty && name.count < 100 && name.range(of: "^[A-Za-z0-9-]+\\.jpg$", options: .regularExpression) != nil
    }
    func contains(_ name: String) -> Bool { valid(name) && FileManager.default.fileExists(atPath: root.appendingPathComponent(name).path) }
    func data(_ name: String) -> Data? {
        guard valid(name) else { return nil }
        return try? Data(contentsOf: root.appendingPathComponent(name))
    }
    func image(_ name: String?, thumbnail: Bool = true) -> UIImage? {
        // [MEDIA-OPT-6] ImageIO builds a thumbnail without first decoding the full image.
        guard let name, valid(name) else { return nil }
        let key = "\(name):\(thumbnail ? "s" : "l")" as NSString
        if let image = cache.object(forKey: key) { return image }
        let url = root.appendingPathComponent(name)
        guard let source = CGImageSourceCreateWithURL(url as CFURL, nil) else { return nil }
        let props: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: thumbnail ? 480 : 1920
        ]
        guard let cg = CGImageSourceCreateThumbnailAtIndex(source, 0, props as CFDictionary) else { return nil }
        let image = UIImage(cgImage: cg)
        cache.setObject(image, forKey: key, cost: cg.bytesPerRow * cg.height)
        return image
    }
    func store(_ data: Data) throws -> String {
        // [MEDIA-LOCAL-4] Validate source dimensions before decoding a potentially huge image.
        guard data.count <= 20 * 1024 * 1024 else { throw MediaFailure.tooLarge }
        guard let source = CGImageSourceCreateWithData(data as CFData, nil),
              let meta = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any],
              let width = meta[kCGImagePropertyPixelWidth] as? Int,
              let height = meta[kCGImagePropertyPixelHeight] as? Int,
              width > 0, height > 0, width <= 12000, height <= 12000,
              let cg = CGImageSourceCreateThumbnailAtIndex(source, 0, [
                  kCGImageSourceCreateThumbnailFromImageAlways: true,
                  kCGImageSourceCreateThumbnailWithTransform: true,
                  kCGImageSourceThumbnailMaxPixelSize: 1920
              ] as CFDictionary) else { throw MediaFailure.unsupported }
        let reduced = UIImage(cgImage: cg)
        guard let jpg = reduced.jpegData(compressionQuality: 0.75) else { throw MediaFailure.unsupported }
        guard jpg.count <= 8 * 1024 * 1024 else { throw MediaFailure.outputTooLarge }
        let name = UUID().uuidString + ".jpg"
        try jpg.write(to: root.appendingPathComponent(name), options: .atomic)
        return name
    }
    func storeRemote(_ bytes: Data, name: String) throws {
        // [NET-MEDIA-2 + MEDIA-OPT-6] Reject oversized or malformed downloads before disk/cache.
        guard valid(name), bytes.count <= 8 * 1024 * 1024,
              bytes.starts(with: [0xFF, 0xD8, 0xFF]),
              let source = CGImageSourceCreateWithData(bytes as CFData, nil),
              let meta = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any],
              let width = meta[kCGImagePropertyPixelWidth] as? Int,
              let height = meta[kCGImagePropertyPixelHeight] as? Int,
              (1...12000).contains(width), (1...12000).contains(height) else { throw MediaFailure.unsupported }
        try bytes.write(to: root.appendingPathComponent(name), options: .atomic)
        cache.removeObject(forKey: "\(name):s" as NSString)
        cache.removeObject(forKey: "\(name):l" as NSString)
    }
    func removeIfUnused(_ name: String, items: [FoundItem]) {
        guard valid(name), !items.contains(where: { $0.photo == name }) else { return }
        cache.removeObject(forKey: "\(name):s" as NSString)
        cache.removeObject(forKey: "\(name):l" as NSString)
        try? FileManager.default.removeItem(at: root.appendingPathComponent(name))
    }
}

enum MediaFailure: LocalizedError {
    case tooLarge, outputTooLarge, unsupported
    var errorDescription: String? {
        switch self {
        case .tooLarge: "Исходное фото больше 20 МБ."
        case .outputTooLarge: "Фото после обработки слишком велико для сервера (8 МБ)."
        case .unsupported: "Не удалось обработать изображение."
        }
    }
}
