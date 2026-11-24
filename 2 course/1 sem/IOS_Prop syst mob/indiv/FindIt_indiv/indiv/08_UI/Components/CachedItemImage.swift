// CachedItemImage.swift
// Назначение: Изображения и их предварительный просмотр.
// Критерии индивидуального задания: [MEDIA-OPT-6].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: ListingCard/ItemDetailView → CachedItemImage → DataStore.photo → кэш и миниатюры.

import Foundation
import SwiftUI
import UIKit
import ImageIO

// [MEDIA-OPT-6] UI изображения берутся из кэша/миниатюр без загрузки из интернета.

struct CachedItemImage: View {
    @EnvironmentObject private var store: DataStore
    let item: FoundItem
    var small = true
    var body: some View {
        Group {
            if let image = store.photo(item.photo, thumbnail: small) {
                Image(uiImage: image).resizable().scaledToFill()
                    .accessibilityLabel("Фото: \(item.title)")
            } else {
                Rectangle().fill(FindItTheme.kindColor(item).opacity(0.09))
                    .overlay {
                        Image(systemName: item.isLost ? "magnifyingglass" : "shippingbox")
                            .font(.system(size: small ? 40 : 68, weight: .ultraLight))
                            .foregroundStyle(FindItTheme.kindColor(item).opacity(0.65))
                    }
                    .accessibilityLabel("Фото отсутствует")
            }
        }
        .clipped()
    }
}

// Create small previews without decoding a full-size camera photograph into memory.
// [MEDIA-OPT-6] Быстрый предпросмотр большого файла через ImageIO.
enum ImagePreview {
    static func make(from data: Data, maxPixel: Int = 520) -> UIImage? {
        guard let source = CGImageSourceCreateWithData(data as CFData, nil) else { return nil }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: maxPixel
        ]
        guard let cg = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else { return nil }
        return UIImage(cgImage: cg)
    }
}
