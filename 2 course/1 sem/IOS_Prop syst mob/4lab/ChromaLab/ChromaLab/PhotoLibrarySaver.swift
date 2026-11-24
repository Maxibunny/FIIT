import Photos
import UIKit

// MARK: - Сохранение снимка в системную «Фото»

/// Единственное место, где приложение запрашивает доступ к медиатеке.
/// Для добавления достаточно addOnly и NSPhotoLibraryAddUsageDescription
/// в Info.plist — полный доступ к чтению для PhotosPicker не нужен.
enum PhotoLibrarySaver {
    static func save(_ image: UIImage, completion: @escaping (Result<Void, Error>) -> Void) {
        PHPhotoLibrary.requestAuthorization(for: .addOnly) { status in
            // Отказ пользователя/родительские ограничения — обычная ситуация.
            guard status == .authorized || status == .limited else {
                DispatchQueue.main.async { completion(.failure(PhotoSaveError.accessDenied)) }
                return
            }

            // PhotoKit регистрирует НОВЫЙ asset, исходное фото не перезаписывается.
            PHPhotoLibrary.shared().performChanges({
                PHAssetChangeRequest.creationRequestForAsset(from: image)
            }, completionHandler: { success, error in
                // Callback PhotoKit может выполняться в фоновом потоке.
                // Единый контракт для вызывающего кода — callback на main.
                DispatchQueue.main.async {
                    if success {
                        completion(.success(()))
                    } else {
                        completion(.failure(error ?? PhotoSaveError.unknown))
                    }
                }
            })
        }
    }
}

/// Сообщения для случаев, когда PhotoKit не вернул понятное описание.
enum PhotoSaveError: LocalizedError {
    case accessDenied
    case unknown

    var errorDescription: String? {
        switch self {
        case .accessDenied:
            return "Нет доступа к добавлению фотографий. Разрешите сохранение в настройках iOS."
        case .unknown:
            return "Система не смогла сохранить фотографию. Проверьте свободное место и повторите попытку."
        }
    }
}
