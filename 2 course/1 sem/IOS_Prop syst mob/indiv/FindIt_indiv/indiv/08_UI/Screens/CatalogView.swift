// CatalogView.swift
// Назначение: Главный экран: поиск, фильтры и сетка.
// Критерии индивидуального задания: [UI-ADAPT-4][UI-NEW-2].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: Главная лента: DataStore.items → ListingSearch → SwiftUI-сетка или UIKit CollectionBoard.

import SwiftUI

// [UI-ADAPT-4 + UI-NEW-2] Главная лента: поиск, фильтры, статистика и адаптивная сетка.

struct CatalogView: View {
    @EnvironmentObject private var store: DataStore
    let onCreate: () -> Void
    @State private var query = ""
    @State private var filter: ListingFilter = .all
    @State private var sort: ListingSort = .newest
    @State private var showResolved = false
    @State private var galleryMode = false
    @State private var chosenID: UUID?
    @State private var showChosen = false
    private let columns = [GridItem(.adaptive(minimum: 162, maximum: 270), spacing: 12)]
    // [UI-NEW-2] Фильтрация без изменения оригинального массива Core Data.
    private var shown: [FoundItem] {
        ListingSearch.results(store.items, query: query, filter: filter, showResolved: showResolved, sort: sort)
    }
    var body: some View {
        VStack(spacing: 0) {
            if galleryMode {
                VStack(spacing: 12) {
                    controls
                    summary
                }
                .padding(.horizontal, 16).padding(.top, 14).padding(.bottom, 10)
                CollectionBoard(items: shown, store: store) { id in
                    chosenID = id; showChosen = true
                }
                .background(FindItTheme.canvas)
            } else {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 20) {
                        hero
                        NetworkStrip()
                        controls
                        summary
                        if let loadError = store.loadError {
                            // [DATA-CORE-4] Вместо бесконечного индикатора показываем ошибку.
                            EmptyHint(icon: "externaldrive.badge.exclamationmark",
                                      heading: "Не удалось открыть хранилище",
                                      subtitle: loadError)
                        } else if !store.ready {
                            ProgressView("Открываем локальную базу…")
                                .frame(maxWidth: .infinity).padding(.vertical, 45)
                        } else if shown.isEmpty {
                            EmptyHint(icon: "sparkle.magnifyingglass", heading: "Пока ничего не найдено", subtitle: "Измените фильтры или добавьте первое объявление")
                        } else {
                            LazyVGrid(columns: columns, alignment: .center, spacing: 12) {
                                ForEach(shown) { item in
                                    // [UI-NAV-2] Сердце отдельно от ссылки: нажатие не открывает детали.
                                    ZStack(alignment: .topTrailing) {
                                        NavigationLink { ItemDetailView(id: item.id) } label: {
                                            ListingCard(item: item, interactiveFavorite: false)
                                        }
                                        .buttonStyle(.plain)
                                        FavoriteButton(id: item.id).padding(10)
                                    }
                                }
                            }
                        }
                    }
                    .padding(.horizontal, 16).padding(.top, 12).padding(.bottom, 28)
                }
                .refreshable { await store.sync(silent: true) }
                .background(FindItTheme.canvas)
            }
        }
        .navigationTitle("FindIt")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button { withAnimation(.easeInOut(duration: 0.2)) { galleryMode.toggle() } } label: {
                    Image(systemName: galleryMode ? "rectangle.grid.1x2" : "square.grid.2x2")
                }.accessibilityLabel(galleryMode ? "Обычная лента" : "Коллекция UIKit")
                Button(action: onCreate) { Image(systemName: "plus.circle.fill") }
                    .accessibilityLabel("Добавить объявление")
            }
        }
        .navigationDestination(isPresented: $showChosen) {
            if let chosenID { ItemDetailView(id: chosenID) }
        }
    }
    // [GRAPHICS-5] Брендовый блок с градиентом и счётчиками.
    private var hero: some View {
        VStack(alignment: .leading, spacing: 17) {
            HStack(alignment: .top, spacing: 12) {
                VStack(alignment: .leading, spacing: 7) {
                    Text("ВЕЩИ ДОЛЖНЫ НАХОДИТЬСЯ")
                        .font(.system(size: 10, weight: .bold, design: .rounded)).tracking(1.2)
                        .foregroundStyle(.white.opacity(0.72))
                    Text("Находите.\nВозвращайте.")
                        .font(.system(.title2, design: .rounded, weight: .bold)).foregroundStyle(.white)
                        .fixedSize(horizontal: false, vertical: true)
                    Text("Пространство добрых находок рядом с вами")
                        .font(.footnote).foregroundStyle(.white.opacity(0.82))
                        .fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 0)
                Image(systemName: "location.magnifyingglass")
                    .font(.system(size: 44, weight: .ultraLight))
                    .foregroundStyle(.white.opacity(0.65))
                    .frame(width: 55, height: 55)
            }
            Button(action: onCreate) {
                Label("Разместить объявление", systemImage: "plus")
                    .font(.subheadline.weight(.bold)).frame(maxWidth: .infinity)
                    .padding(.vertical, 12)
                    .foregroundStyle(FindItTheme.navy)
                    .background(.white, in: RoundedRectangle(cornerRadius: 13))
            }
            .buttonStyle(.plain)
            HStack(spacing: 8) {
                heroMetric("Потеряно", store.items.filter { $0.isLost && !$0.resolved }.count)
                heroMetric("Найдено", store.items.filter { !$0.isLost && !$0.resolved }.count)
                heroMetric("Возвращено", store.items.filter(\.resolved).count)
            }
        }
        .padding(19)
        .background(FindItTheme.hero, in: RoundedRectangle(cornerRadius: 26, style: .continuous))
        .accessibilityElement(children: .contain)
    }
    private func heroMetric(_ name: String, _ value: Int) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            Text(value.formatted()).font(.title3.weight(.bold)).contentTransition(.numericText())
            Text(name).font(.system(size: 10, weight: .medium)).lineLimit(1).minimumScaleFactor(0.7)
        }
        .foregroundStyle(.white)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(10)
        .background(.white.opacity(0.13), in: RoundedRectangle(cornerRadius: 13))
    }
    // [UI-NEW-2] Поиск и сегментированный Picker.
    private var controls: some View {
        VStack(spacing: 12) {
            HStack(spacing: 10) {
                Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                TextField("Название, описание или автор", text: $query)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.search)
                if !query.isEmpty { Button { query = "" } label: { Image(systemName: "xmark.circle.fill") } .foregroundStyle(.secondary) }
            }
            .padding(.horizontal, 14).frame(minHeight: 46)
            .background(FindItTheme.paper, in: RoundedRectangle(cornerRadius: 14))
            Picker("Тип", selection: $filter) {
                ForEach(ListingFilter.allCases) { Text($0.rawValue).tag($0) }
            }.pickerStyle(.segmented)
        }
    }
    // [UI-NEW-2] Дополнительное меню сортировки и скрытия закрытых записей.
    private var summary: some View {
        HStack(spacing: 8) {
            Text("Объявления").font(.title3.weight(.bold))
            Text("\(shown.count)").font(.subheadline.weight(.semibold)).foregroundStyle(.secondary)
            Spacer(minLength: 0)
            Menu {
                Picker("Сортировка", selection: $sort) { ForEach(ListingSort.allCases) { Text($0.rawValue).tag($0) } }
                Toggle("Показывать закрытые", isOn: $showResolved)
            } label: {
                Label("Фильтры", systemImage: "slider.horizontal.3")
                    .font(.subheadline.weight(.medium))
            }
        }
    }
}
