// RootView.swift
// Назначение: Навигация: TabView, NavigationStack, модальные окна.
// Критерии индивидуального задания: [UI-NAV-2].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: ContentView → RootView (4 вкладки, NavigationStack и modal EditorScreen).

import SwiftUI

// [UI-NAV-2] Четыре вкладки, вложенные NavigationStack и модальная форма.

struct RootView: View {
    @EnvironmentObject private var store: DataStore
    @State private var create = false
    @State private var selectedTab = 0
    var body: some View {
        // [UI-NAV-2] Нелинейная навигация: вкладки + NavigationStack + sheet.
        TabView(selection: $selectedTab) {
            NavigationStack { CatalogView(onCreate: { create = true }) }
                .tabItem { Label("Главная", systemImage: "square.grid.2x2") }.tag(0)
            NavigationStack { MapScreen(onCreate: { create = true }) }
                .tabItem { Label("Карта", systemImage: "map") }.tag(1)
            NavigationStack { FavoritesView() }
                .tabItem { Label("Избранное", systemImage: "heart") }.tag(2)
            NavigationStack { ProfileScreen(onCreate: { create = true }) }
                .tabItem { Label("Профиль", systemImage: "person.crop.circle") }.tag(3)
        }
        .sheet(isPresented: $create) { NavigationStack { EditorScreen() } }
        .alert("FindIt", isPresented: Binding(get: { store.message != nil }, set: { if !$0 { store.message = nil } })) {
            Button("Закрыть", role: .cancel) { store.message = nil }
        } message: { Text(store.message ?? "") }
        .task { await store.sync(silent: true) }
        // [DATA-SYNC-4] Повторная синхронизация после возвращения соединения.
        .onReceive(store.$online) { connected in
            if connected { Task { await store.sync(silent: true) } }
        }
        .onReceive(store.$ready) { ready in
            if ready { Task { await store.sync(silent: true) } }
        }
    }
}
