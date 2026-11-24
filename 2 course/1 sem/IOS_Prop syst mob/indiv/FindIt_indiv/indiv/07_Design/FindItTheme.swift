// FindItTheme.swift
// Назначение: Палитра, бейджи, поверхности, пустые состояния.
// Критерии индивидуального задания: [GRAPHICS-5][UI-ADAPT-4].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: Общие цвета и UI-компоненты используются несколькими экранами для единого внешнего вида.

import SwiftUI
import UIKit

// One restrained design system across all tabs; dynamic type and safe areas are respected.
// [GRAPHICS-5] Единая палитра и системные динамические фоны.
enum FindItTheme {
    static let navy = Color(red: 0.08, green: 0.18, blue: 0.27)
    static let teal = Color(red: 0.02, green: 0.49, blue: 0.48)
    static let turquoise = Color(red: 0.11, green: 0.68, blue: 0.64)
    static let orange = Color(red: 0.87, green: 0.43, blue: 0.20)
    static let canvas = Color(uiColor: .systemGroupedBackground)
    static let paper = Color(uiColor: .secondarySystemGroupedBackground)
    static let hairline = Color(uiColor: .separator).opacity(0.30)
    static func kindColor(_ item: FoundItem) -> Color { item.isLost ? orange : teal }
    static let hero = LinearGradient(colors: [navy, Color(red: 0.06, green: 0.34, blue: 0.43), teal], startPoint: .topLeading, endPoint: .bottomTrailing)
}

struct Surface<Content: View>: View {
    let content: Content
    init(@ViewBuilder content: () -> Content) { self.content = content() }
    var body: some View {
        content.padding(16)
            .background(FindItTheme.paper, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).strokeBorder(FindItTheme.hairline))
    }
}

struct StatusBadge: View {
    let item: FoundItem
    var body: some View {
        Label(item.isDemo ? "Демо · " + item.readableStatus : item.readableStatus, systemImage: item.resolved ? "checkmark.circle.fill" : item.isLost ? "magnifyingglass" : "checkmark.seal.fill")
            .font(.caption2.weight(.semibold))
            .lineLimit(1)
            .foregroundStyle(item.resolved ? Color.secondary : FindItTheme.kindColor(item))
            .padding(.horizontal, 9).padding(.vertical, 6)
            .background((item.resolved ? Color.secondary : FindItTheme.kindColor(item)).opacity(0.11), in: Capsule())
            .accessibilityLabel(item.readableStatus)
    }
}

struct EmptyHint: View {
    let icon: String
    let heading: String
    let subtitle: String
    var body: some View {
        VStack(spacing: 12) {
            Image(systemName: icon).font(.system(size: 34, weight: .light))
                .foregroundStyle(FindItTheme.teal).frame(width: 82, height: 82)
                .background(FindItTheme.teal.opacity(0.08), in: Circle())
            Text(heading).font(.headline)
            Text(subtitle).font(.subheadline).foregroundStyle(.secondary).multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 24).padding(.vertical, 45)
    }
}
