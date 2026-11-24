import SwiftUI

/// Подробный экран — вторая обязательная часть задания.
struct PokemonDetailView: View {
    let summary: PokemonSummary

    // Модель привязана к конкретному покемону и живёт столько же, сколько экран.
    @StateObject private var model: PokemonDetailViewModel
    @EnvironmentObject private var favorites: FavoritesStore
    @EnvironmentObject private var network: NetworkMonitor

    init(summary: PokemonSummary) {
        self.summary = summary
        _model = StateObject(wrappedValue: PokemonDetailViewModel(summary: summary))
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 18) {
                if network.status == .offline {
                    NetworkBanner()
                        .clipShape(RoundedRectangle(cornerRadius: 14))
                }

                if let details = model.details {
                    detailContent(details)
                } else if model.isLoading {
                    ProgressView("Загрузка сведений…")
                        .frame(maxWidth: .infinity, minHeight: 320)
                } else {
                    EmptyStateView(
                        symbol: "exclamationmark.arrow.triangle.2.circlepath",
                        title: "Не удалось получить данные",
                        message: model.errorMessage ?? "Проверьте соединение и повторите попытку.",
                        actionTitle: "Повторить",
                        action: { Task { await model.reload() } }
                    )
                    .frame(minHeight: 320)
                }
            }
            .padding(16)
        }
        .background(Color(uiColor: .systemGroupedBackground))
        .navigationTitle(summary.displayName)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button {
                    favorites.toggle(summary)
                } label: {
                    Image(systemName: favorites.contains(summary) ? "star.fill" : "star")
                }
                .accessibilityLabel(favorites.contains(summary) ? "Удалить из избранного" : "В избранное")
            }
        }
        // Свайп вниз на карточке тоже обновляет данные по сети.
        .refreshable { await model.reload() }
        .task { await model.loadIfNeeded() }
    }

    /// Складываем экран из небольших секций: каждая показывает одну часть ответа API.
    @ViewBuilder
    private func detailContent(_ details: PokemonDetails) -> some View {
        VStack(spacing: 9) {
            AsyncImage(url: details.artworkURL) { phase in
                switch phase {
                case .success(let image):
                    image.resizable().scaledToFit()
                case .empty, .failure:
                    Image(systemName: "circle.hexagongrid.fill")
                        .resizable().scaledToFit()
                        .padding(48)
                        .foregroundStyle(.tertiary)
                @unknown default:
                    Image(systemName: "questionmark.circle")
                }
            }
            .frame(height: 230)
            .frame(maxWidth: .infinity)

            Text(summary.numberLabel)
                .font(.subheadline.monospacedDigit())
                .foregroundStyle(.secondary)
            Text(summary.displayName)
                .font(.largeTitle.bold())

            HStack(spacing: 8) {
                ForEach(details.types.sorted(by: { $0.slot < $1.slot }), id: \.slot) { slot in
                    Text(PokemonAppearance.typeName(slot.type.name))
                        .font(.subheadline.weight(.semibold))
                        .padding(.horizontal, 13)
                        .padding(.vertical, 7)
                        .background(PokemonAppearance.typeColor(slot.type.name).opacity(0.16))
                        .foregroundStyle(PokemonAppearance.typeColor(slot.type.name))
                        .clipShape(Capsule())
                }
            }
            .padding(.bottom, 10)
        }
        .frame(maxWidth: .infinity)

        if model.isFromCache {
            Label("Показаны сохранённые сведения", systemImage: "internaldrive")
                .font(.footnote)
                .foregroundStyle(.secondary)
        }
        if let error = model.errorMessage {
            Label(error, systemImage: "exclamationmark.triangle")
                .font(.footnote)
                .foregroundStyle(.orange)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        if model.isLoading {
            ProgressView("Обновление сведений…")
                .font(.footnote)
        }

        VStack(alignment: .leading, spacing: 15) {
            Text("Основные данные")
                .font(.title3.bold())
            HStack(spacing: 12) {
                MetricTile(title: "Рост", value: String(format: "%.1f м", details.heightInMeters), symbol: "ruler")
                MetricTile(title: "Вес", value: String(format: "%.1f кг", details.weightInKilograms), symbol: "scalemass")
            }
            if let experience = details.baseExperience {
                Label("Базовый опыт: \(experience)", systemImage: "sparkles")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
        }
        .sectionCard()

        VStack(alignment: .leading, spacing: 14) {
            Text("Характеристики")
                .font(.title3.bold())
            ForEach(details.stats, id: \.stat.name) { stat in
                VStack(alignment: .leading, spacing: 6) {
                    HStack {
                        Text(PokemonAppearance.statName(stat.stat.name))
                        Spacer()
                        Text("\(stat.baseStat)")
                            .monospacedDigit()
                            .foregroundStyle(.secondary)
                    }
                    .font(.subheadline)
                    // 255 — шкала отображения, а не утверждение о максимуме всех статов.
                    ProgressView(value: Double(min(stat.baseStat, 255)), total: 255)
                        .tint(.accentColor)
                }
            }
        }
        .sectionCard()

        VStack(alignment: .leading, spacing: 12) {
            Text("Способности")
                .font(.title3.bold())
            ForEach(details.abilities, id: \.ability.name) { entry in
                HStack {
                    Image(systemName: "bolt.circle.fill")
                        .foregroundStyle(.orange)
                    Text(PokemonAppearance.readableName(entry.ability.name))
                    Spacer()
                    if entry.isHidden {
                        Text("Скрытая")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
                .font(.subheadline)
            }
        }
        .sectionCard()

        // Ссылка на первоисточник данных пригодится и при защите лабораторной.
        if let number = summary.number,
           let url = URL(string: "https://pokeapi.co/api/v2/pokemon/\(number)/") {
            Link(destination: url) {
                Label("Посмотреть JSON в PokéAPI", systemImage: "arrow.up.right.square")
                    .font(.footnote)
            }
            .padding(.vertical, 10)
        }
    }
}

/// Переиспользуемая ячейка с метрикой (рост, вес).
private struct MetricTile: View {
    let title: String
    let value: String
    let symbol: String

    var body: some View {
        VStack(alignment: .leading, spacing: 9) {
            Label(title, systemImage: symbol)
                .font(.caption)
                .foregroundStyle(.secondary)
            Text(value)
                .font(.title3.bold())
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(Color(uiColor: .tertiarySystemGroupedBackground))
        .clipShape(RoundedRectangle(cornerRadius: 12))
    }
}

/// Модификатор для единого оформления блоков на экране подробной информации.
private struct SectionCardModifier: ViewModifier {
    func body(content: Content) -> some View {
        content
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(18)
            .background(Color(uiColor: .secondarySystemGroupedBackground))
            .clipShape(RoundedRectangle(cornerRadius: 18))
    }
}

private extension View {
    func sectionCard() -> some View {
        modifier(SectionCardModifier())
    }
}
