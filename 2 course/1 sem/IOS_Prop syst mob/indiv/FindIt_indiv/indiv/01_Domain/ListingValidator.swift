// ListingValidator.swift
// Назначение: Правила проверки введённых данных.
// Критерии индивидуального задания: [UI-NEW-2].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: Вызывается из EditorScreen до сохранения: блокирует пустой заголовок, слишком длинное описание и отсутствие точки.

import Foundation

// [UI-NEW-2] Единая проверка формы: заголовок, описание и выбранная точка.

struct ListingValidator {
    static func validatedTitle(_ value: String) -> String? {
        let result = value.trimmingCharacters(in: .whitespacesAndNewlines)
        return (1...90).contains(result.count) ? result : nil
    }
    // Невалидная форма блокирует «Сохранить», а Core Data валидирует повторно.
    static func canSubmit(title: String, description: String, coordinateIsSet: Bool) -> Bool {
        validatedTitle(title) != nil && description.count <= 2000 && coordinateIsSet
    }
}
