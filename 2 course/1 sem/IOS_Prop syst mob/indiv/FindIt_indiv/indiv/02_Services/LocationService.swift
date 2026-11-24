// LocationService.swift
// Назначение: Определение местоположения и права доступа.
// Критерии индивидуального задания: [MAPS-5][DEVICE-5].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: Вызывается по кнопке «Моё место»: CLLocationManager → @Published position/errorMessage → EditorScreen/MapScreen.

import Foundation
import Combine
import CoreLocation

// [MAPS-5 + DEVICE-5] Геолокация через CLLocationManager с запросом разрешения.

@MainActor final class LocationService: NSObject, ObservableObject, CLLocationManagerDelegate {
    @Published private(set) var position: CLLocationCoordinate2D?
    @Published private(set) var permission: CLAuthorizationStatus = .notDetermined
    @Published private(set) var errorMessage: String?
    private let manager = CLLocationManager()
    override init() {
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyHundredMeters
        permission = manager.authorizationStatus
    }
    // [MAPS-5] Разрешение запрашивается по нажатию «Я здесь».
    func request() {
        errorMessage = nil
        switch manager.authorizationStatus {
        case .notDetermined: manager.requestWhenInUseAuthorization()
        case .authorizedWhenInUse, .authorizedAlways: manager.requestLocation()
        default: errorMessage = "Разрешите доступ к геопозиции в настройках iOS."
        }
    }
    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        permission = manager.authorizationStatus
        switch permission {
        case .authorizedWhenInUse, .authorizedAlways:
            errorMessage = nil
            manager.requestLocation()
        case .denied, .restricted:
            // [MAPS-5] Иначе EditorScreen бесконечно показывает ожидание координат.
            errorMessage = "Доступ к геопозиции запрещён. Выберите точку на карте вручную или откройте настройки iOS."
        case .notDetermined:
            break // ждём выбора пользователя в системном диалоге
        @unknown default:
            errorMessage = "Не удалось определить разрешение геолокации."
        }
    }
    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        position = locations.last?.coordinate
        errorMessage = nil
    }
    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) { errorMessage = error.localizedDescription }
}
