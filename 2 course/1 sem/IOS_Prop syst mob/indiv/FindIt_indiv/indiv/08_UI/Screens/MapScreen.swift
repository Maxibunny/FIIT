// MapScreen.swift
// Назначение: Карта и отметки объявлений.
// Критерии индивидуального задания: [MAPS-5][UI-NAV-2].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: DataStore.items → маркеры MapKit; LocationService управляет позиционированием; выбор метки → детали.

import SwiftUI
import MapKit

// [MAPS-5 + UI-NAV-2] Карта объявлений с фильтрами и переходом в детали.

struct MapScreen: View {
    @EnvironmentObject private var store: DataStore
    let onCreate: () -> Void
    @State private var filter: ListingFilter = .all
    @State private var chosen: UUID?
    @State private var position: MapCameraPosition = .automatic
    @State private var initializedRegion = false
    private var pins: [FoundItem] { store.items.filter { !$0.resolved && filter.includes($0) } }

    var body: some View {
        // [MAPS-5] Маркеры отображают только активные записи выбранной категории.
        Map(position: $position, selection: $chosen) {
            UserAnnotation()
            ForEach(pins) { item in
                Marker(item.title, systemImage: item.isLost ? "magnifyingglass" : "checkmark", coordinate: item.coordinate)
                    .tint(FindItTheme.kindColor(item)).tag(item.id)
            }
        }
        .mapControls { MapCompass(); MapScaleView() }
        .onAppear { focusOnListingsIfNeeded() }
        .onChange(of: pins.count) { _, _ in focusOnListingsIfNeeded() }
        .onChange(of: filter) { _, _ in
            // [MAPS-5] Старая выбранная метка больше не должна оставаться активной.
            chosen = nil
            if let first = pins.first, initializedRegion {
                position = .region(MKCoordinateRegion(center: first.coordinate,
                    span: MKCoordinateSpan(latitudeDelta: 0.065, longitudeDelta: 0.065)))
            }
        }
        .overlay(alignment: .top) {
            VStack(spacing: 9) {
                Picker("Категория", selection: $filter) {
                    ForEach(ListingFilter.allCases) { Text($0.rawValue).tag($0) }
                }.pickerStyle(.segmented)
                HStack {
                    Label("Точек: \(pins.count)", systemImage: "mappin.and.ellipse").font(.caption.weight(.semibold))
                    Spacer()
                    Button { store.location.request() } label: {
                        Label("Я здесь", systemImage: "location.fill")
                    }.font(.caption.weight(.semibold))
                }.foregroundStyle(FindItTheme.navy)
            }
            .padding(13)
            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 18))
            .padding(.horizontal, 16).padding(.top, 10)
        }
        .safeAreaInset(edge: .bottom) {
            if let chosen, let item = pins.first(where: { $0.id == chosen }) {
                NavigationLink { ItemDetailView(id: item.id) } label: {
                    ListingRow(item: item)
                        .padding(9)
                        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 22))
                }
                .buttonStyle(.plain)
                .padding(.horizontal, 12).padding(.bottom, 8)
            }
        }
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button(action: onCreate) { Image(systemName: "plus.circle.fill") }
                    .accessibilityLabel("Добавить объявление")
            }
        }
        .onReceive(store.location.$position) { location in
            if let location {
                withAnimation(.easeInOut(duration: 0.4)) {
                    position = .region(MKCoordinateRegion(center: location, span: MKCoordinateSpan(latitudeDelta: 0.025, longitudeDelta: 0.025)))
                }
            }
        }
        .navigationTitle("Карта")
        .navigationBarTitleDisplayMode(.inline)
    }

    // [MAPS-5] Initial map camera uses existing listing coordinates, not a random world view.
    private func focusOnListingsIfNeeded() {
        guard !initializedRegion, let first = pins.first else { return }
        initializedRegion = true
        position = .region(MKCoordinateRegion(center: first.coordinate,
            span: MKCoordinateSpan(latitudeDelta: 0.065, longitudeDelta: 0.065)))
    }
}
