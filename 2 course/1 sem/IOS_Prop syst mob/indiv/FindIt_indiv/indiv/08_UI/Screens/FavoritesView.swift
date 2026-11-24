// FavoritesView.swift
// Назначение: Экран избранного.
// Критерии индивидуального задания: [UI-NAV-2].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: Из DataStore.items показывает ID, отмеченные в FavoritesStore; детали открываются в NavigationStack.

import SwiftUI

// [UI-NAV-2 + UI-NEW-2] Отдельная вкладка сохранённых объявлений.

struct FavoritesView: View {
    @EnvironmentObject private var store: DataStore
    private let columns = [GridItem(.adaptive(minimum: 162, maximum: 270), spacing: 12)]
    // [UI-NEW-2] Избранные UUID фильтруют живые записи; удалённые не показываются.
    private var list: [FoundItem] { store.items.filter { store.favorites.contains($0.id) } }
    var body: some View {
        Group {
            if list.isEmpty {
                EmptyHint(icon: "heart", heading: "Здесь будут избранные", subtitle: "Нажмите на сердечко в карточке, чтобы сохранить объявление")
                    .frame(maxHeight: .infinity)
                    .background(FindItTheme.canvas)
            } else {
                ScrollView {
                    LazyVGrid(columns: columns, spacing: 12) {
                        ForEach(list) { item in
                            ZStack(alignment: .topTrailing) {
                                NavigationLink { ItemDetailView(id: item.id) } label: {
                                    ListingCard(item: item, interactiveFavorite: false)
                                }.buttonStyle(.plain)
                                FavoriteButton(id: item.id).padding(10)
                            }
                        }
                    }.padding(16)
                }.background(FindItTheme.canvas)
            }
        }
        .navigationTitle("Избранное")
    }
}
