// CollectionBoard.swift
// Назначение: UIKit UICollectionView для режима галереи.
// Критерии индивидуального задания: [UI-COL-2][UI-ADAPT-4].
// Основано на рабочем FindItComplete.swift; изменённые участки отмечены ниже.

// СВЯЗИ: CatalogView может переключиться на UIKit UICollectionView; выбор карточки открывает ItemDetailView.

import SwiftUI
import UIKit

// [UI-COL-2] REAL UIKit UICollectionView embedded with UIViewControllerRepresentable.
// [UI-ADAPT-4] CompositionalLayout chooses 1/2/3 columns based on available width.
struct CollectionBoard: UIViewControllerRepresentable {
    let items: [FoundItem]
    let store: DataStore
    let onOpen: (UUID) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(store: store, onOpen: onOpen) }
    func makeUIViewController(context: Context) -> UICollectionViewController {
        let layout = UICollectionViewCompositionalLayout { _, environment in
            let width = environment.container.effectiveContentSize.width
            let count = width >= 650 ? 3 : width >= 340 ? 2 : 1
            let itemSize = NSCollectionLayoutSize(widthDimension: .fractionalWidth(1.0 / CGFloat(count)), heightDimension: .estimated(270))
            let element = NSCollectionLayoutItem(layoutSize: itemSize)
            element.contentInsets = NSDirectionalEdgeInsets(top: 6, leading: 6, bottom: 6, trailing: 6)
            let size = NSCollectionLayoutSize(widthDimension: .fractionalWidth(1), heightDimension: .estimated(270))
            let group = NSCollectionLayoutGroup.horizontal(layoutSize: size, subitem: element, count: count)
            let section = NSCollectionLayoutSection(group: group)
            section.contentInsets = NSDirectionalEdgeInsets(top: 8, leading: 10, bottom: 20, trailing: 10)
            return section
        }
        let controller = UICollectionViewController(collectionViewLayout: layout)
        controller.collectionView.backgroundColor = UIColor.systemGroupedBackground
        controller.collectionView.register(UICollectionViewCell.self, forCellWithReuseIdentifier: "listing")
        controller.collectionView.dataSource = context.coordinator
        controller.collectionView.delegate = context.coordinator
        return controller
    }
    func updateUIViewController(_ controller: UICollectionViewController, context: Context) {
        context.coordinator.onOpen = onOpen
        // Avoid resetting scrolling every time unrelated @Published state changes.
        guard context.coordinator.items != items else { return }
        context.coordinator.items = items
        controller.collectionView.reloadData()
    }
    final class Coordinator: NSObject, UICollectionViewDataSource, UICollectionViewDelegate {
        var items: [FoundItem] = []
        let store: DataStore
        var onOpen: (UUID) -> Void
        init(store: DataStore, onOpen: @escaping (UUID) -> Void) { self.store = store; self.onOpen = onOpen }
        func collectionView(_ collectionView: UICollectionView, numberOfItemsInSection section: Int) -> Int { items.count }
        func collectionView(_ collectionView: UICollectionView, cellForItemAt indexPath: IndexPath) -> UICollectionViewCell {
            let cell = collectionView.dequeueReusableCell(withReuseIdentifier: "listing", for: indexPath)
            let item = items[indexPath.item]
            cell.contentConfiguration = UIHostingConfiguration {
                ListingCard(item: item).environmentObject(store)
            }.margins(.all, 0)
            return cell
        }
        func collectionView(_ collectionView: UICollectionView, didSelectItemAt indexPath: IndexPath) {
            guard items.indices.contains(indexPath.item) else { return }
            onOpen(items[indexPath.item].id)
        }
    }
}
