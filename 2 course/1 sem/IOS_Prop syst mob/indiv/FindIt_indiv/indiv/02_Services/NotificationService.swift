// NotificationService.swift
// Назначение: Локальные уведомления о своих объявлениях.
// Критерии индивидуального задания: [NOTIFY-5].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: DataStore включает/отключает напоминания; UNUserNotificationCenter создаёт локальное уведомление на 24 часа.

import Foundation
import Combine
import UserNotifications

// [NOTIFY-5] Только локальные уведомления UNUserNotificationCenter, не APNs.

@MainActor final class NotificationService: ObservableObject {
    @Published private(set) var allowed = false
    @Published private(set) var errorMessage: String?
    // [NOTIFY-5] Сначала запрос разрешения у пользователя.
    func requestPermission() async {
        do {
            allowed = try await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .badge, .sound])
            errorMessage = allowed ? nil : "Уведомления запрещены. Разрешите их в настройках iOS."
        } catch { allowed = false; errorMessage = error.localizedDescription }
    }
    // Local notification: user-controlled reminder, not a claim of remote push delivery.
    // [NOTIFY-5] Напоминание через 24 часа для собственных активных записей.
    func scheduleReminder(for item: FoundItem) async {
        let settings = await UNUserNotificationCenter.current().notificationSettings()
        guard settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional else {
            errorMessage = "Нет разрешения на уведомления."
            return
        }
        let content = UNMutableNotificationContent()
        content.title = "Ваше объявление в FindIt"
        content.body = "«\(item.title)» всё ещё актуально? При необходимости обновите его."
        content.sound = .default
        let request = UNNotificationRequest(identifier: "reminder-\(item.id.uuidString)", content: content,
                                            trigger: UNTimeIntervalNotificationTrigger(timeInterval: 24 * 60 * 60, repeats: false))
        do { try await UNUserNotificationCenter.current().add(request); errorMessage = nil }
        catch { errorMessage = error.localizedDescription }
    }
    func cancel(_ id: UUID) {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: ["reminder-\(id.uuidString)"])
    }
}
