// ListingComponents.swift
// Назначение: Карточки, кнопка избранного и сетевой статус.
// Критерии индивидуального задания: [UI-NEW-2][NET-UX-4].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: Переиспользуемые карточки в CatalogView, FavoritesView, MapScreen и состояния сети.

import SwiftUI

// [UI-NEW-2] Кнопка избранного вынесена отдельно от NavigationLink (без вложенных кнопок).
struct FavoriteButton: View {
    @EnvironmentObject private var store: DataStore
    let id: UUID
    var body: some View {
        Button { store.toggleFavorite(id) } label: {
            Image(systemName: store.favorites.contains(id) ? "heart.fill" : "heart")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(store.favorites.contains(id) ? Color.red : Color.primary)
                .frame(width: 36, height: 36)
                .background(.regularMaterial, in: Circle())
        }
        .accessibilityLabel(store.favorites.contains(id) ? "Удалить из избранного" : "Добавить в избранное")
        .buttonStyle(.plain)
    }
}

struct ListingCard: View {
    @EnvironmentObject private var store: DataStore
    let item: FoundItem
    var interactiveFavorite = true
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ZStack(alignment: .topTrailing) {
                CachedItemImage(item: item).frame(maxWidth: .infinity).frame(height: 158).clipped()
                if interactiveFavorite {
                    FavoriteButton(id: item.id)
                        .padding(10)
                }
            }
            VStack(alignment: .leading, spacing: 9) {
                StatusBadge(item: item)
                Text(item.title)
                    .font(.subheadline.weight(.bold)).foregroundStyle(.primary)
                    .lineLimit(2).frame(maxWidth: .infinity, minHeight: 37, alignment: .topLeading)
                HStack(spacing: 5) {
                    Image(systemName: "clock")
                    Text(item.date, style: .date)
                }
                .font(.caption2).foregroundStyle(.secondary)
            }
            .padding(.horizontal, 12).padding(.top, 12).padding(.bottom, 14)
        }
        .background(FindItTheme.paper, in: RoundedRectangle(cornerRadius: 19, style: .continuous))
        .clipShape(RoundedRectangle(cornerRadius: 19, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 19, style: .continuous).strokeBorder(FindItTheme.hairline))
        .contentShape(RoundedRectangle(cornerRadius: 19))
    }
}

struct ListingRow: View {
    let item: FoundItem
    var body: some View {
        HStack(spacing: 12) {
            CachedItemImage(item: item).frame(width: 84, height: 84)
                .clipShape(RoundedRectangle(cornerRadius: 13, style: .continuous))
            VStack(alignment: .leading, spacing: 7) {
                Text(item.title).font(.subheadline.weight(.semibold)).lineLimit(2)
                StatusBadge(item: item)
                Text(item.date, style: .date).font(.caption).foregroundStyle(.secondary)
            }
            Spacer(minLength: 0)
            Image(systemName: "chevron.right").font(.caption.weight(.bold)).foregroundStyle(.tertiary)
        }
        .padding(12)
        .background(FindItTheme.paper, in: RoundedRectangle(cornerRadius: 18))
    }
}

// [NET-UX-4] Пользователь видит офлайн-режим и ход синхронизации.
struct NetworkStrip: View {
    @EnvironmentObject private var store: DataStore
    var body: some View {
        if !store.online {
            Label("Нет подключения · изменения сохраняются на устройстве", systemImage: "wifi.slash")
                .font(.caption).foregroundStyle(.secondary)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 12).padding(.vertical, 10)
                .background(.orange.opacity(0.10), in: RoundedRectangle(cornerRadius: 12))
        } else if store.syncing {
            HStack(spacing: 8) { ProgressView(); Text("Синхронизация объявлений и фото…") }
                .font(.caption).frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}
