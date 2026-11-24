// ItemDetailView.swift
// Назначение: Просмотр объявления, маршрут, правка и удаление.
// Критерии индивидуального задания: [UI-NAV-2][MAPS-5].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: Подробности по ID; вызовы DataStore.save/delete, переход к EditorScreen и маршруту Apple Maps.

import SwiftUI
import MapKit

// [UI-NAV-2 + MAPS-5] Детали, связь с владельцем, маршрут и управление записью.

struct ItemDetailView: View {
    @EnvironmentObject private var store: DataStore
    @Environment(\.dismiss) private var dismiss
    @State private var editing = false
    @State private var confirmingDelete = false
    let id: UUID

    var body: some View {
        Group {
            if let item = store.items.first(where: { $0.id == id }) {
                ScrollView {
                    VStack(alignment: .leading, spacing: 17) {
                        CachedItemImage(item: item, small: false)
                            .frame(maxWidth: .infinity).frame(height: 260)
                            .background(FindItTheme.paper)
                            .clipShape(RoundedRectangle(cornerRadius: 22))
                        HStack {
                            StatusBadge(item: item)
                            Spacer()
                            Button { store.toggleFavorite(item.id) } label: {
                                Image(systemName: store.favorites.contains(item.id) ? "heart.fill" : "heart")
                                    .font(.title3.weight(.semibold))
                                    .foregroundStyle(store.favorites.contains(item.id) ? Color.red : FindItTheme.teal)
                                    .frame(width: 44, height: 44)
                                    .background(FindItTheme.paper, in: Circle())
                            }.accessibilityLabel("Избранное")
                        }
                        Text(item.title).font(.system(.largeTitle, design: .rounded, weight: .bold))
                            .fixedSize(horizontal: false, vertical: true)
                        Label(item.date.formatted(date: .long, time: .shortened), systemImage: "clock")
                            .font(.subheadline).foregroundStyle(.secondary)
                        Surface {
                            VStack(alignment: .leading, spacing: 12) {
                                Label("Описание", systemImage: "text.alignleft").font(.headline)
                                Text(item.note.isEmpty ? "Дополнительное описание не указано" : item.note)
                                    .font(.body).foregroundStyle(.secondary).textSelection(.enabled)
                                if let contact = item.contact, !contact.isEmpty {
                                    if let url = item.contactURL {
                                        Link(destination: url) {
                                            Label("Связаться: \(contact)", systemImage: "envelope")
                                                .font(.subheadline.weight(.medium))
                                        }
                                    } else {
                                        Label("Контакт: \(contact)", systemImage: "envelope")
                                            .font(.subheadline).foregroundStyle(.secondary).textSelection(.enabled)
                                    }
                                }
                                Divider()
                                Label("Автор: \(item.owner)", systemImage: "person.crop.circle")
                                    .font(.subheadline).foregroundStyle(.secondary)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        Text("Место на карте").font(.title3.weight(.bold))
                        Map(initialPosition: .region(MKCoordinateRegion(center: item.coordinate,
                                                                         span: MKCoordinateSpan(latitudeDelta: 0.018, longitudeDelta: 0.018)))) {
                            Marker(item.title, coordinate: item.coordinate).tint(FindItTheme.kindColor(item))
                        }
                        .frame(height: 220)
                        .clipShape(RoundedRectangle(cornerRadius: 20))
                        // [MAPS-5] Передаём точку в Apple Maps для построения маршрута.
                        Button {
                            MKMapItem(placemark: MKPlacemark(coordinate: item.coordinate))
                                .openInMaps(launchOptions: [MKLaunchOptionsDirectionsModeKey: MKLaunchOptionsDirectionsModeWalking])
                        } label: {
                            Label("Проложить маршрут", systemImage: "arrow.triangle.turn.up.right.diamond.fill")
                                .font(.subheadline.weight(.semibold)).frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.borderedProminent).controlSize(.large)
                        if store.isMine(item) {
                            Surface {
                                VStack(alignment: .leading, spacing: 13) {
                                    Text("Управление объявлением").font(.headline)
                                    // [DATA-CORE-4] Изменение статуса записывается в Core Data.
                                    Button(item.resolved ? "Вернуть в активные" : "Отметить решённым") {
                                        var changed = item; changed.resolved.toggle(); _ = store.save(changed)
                                    }
                                    .font(.subheadline.weight(.semibold))
                                    Button { editing = true } label: { Label("Редактировать", systemImage: "pencil") }
                                        .font(.subheadline.weight(.semibold))
                                    Divider()
                                    Button(role: .destructive) { confirmingDelete = true } label: {
                                        Label("Удалить объявление", systemImage: "trash")
                                    }.font(.subheadline.weight(.semibold))
                                }.frame(maxWidth: .infinity, alignment: .leading)
                            }
                        }
                    }.padding(.horizontal, 16).padding(.top, 10).padding(.bottom, 30)
                }
                .background(FindItTheme.canvas)
                .sheet(isPresented: $editing) { NavigationStack { EditorScreen(editing: item) } }
                // [UI-NEW-2] Подтверждение защищает от случайного удаления.
                .confirmationDialog("Удалить объявление?", isPresented: $confirmingDelete, titleVisibility: .visible) {
                    Button("Удалить без возможности восстановления", role: .destructive) {
                        if store.delete(item) { dismiss() }
                    }
                } message: { Text("С устройства будет удалена запись и её фотография. При синхронизации удаление передастся на сервер.") }
            } else {
                EmptyHint(icon: "tray", heading: "Объявление не найдено", subtitle: "Оно могло быть удалено или перемещено")
            }
        }
        .navigationTitle("Объявление")
        .navigationBarTitleDisplayMode(.inline)
    }
}
