import SwiftUI

/// Общая строка каталога и избранного.
struct PokemonRow: View {
    let pokemon: PokemonSummary

    var body: some View {
        HStack(spacing: 14) {
            // ЛАБА 6: миниатюра из RAM/файла; HTTPS нужен только один раз.
            CachedPokemonImage(url: pokemon.thumbnailURL, placeholderPadding: 15)
                .frame(width: 65, height: 65)
                .background(Color(uiColor: .secondarySystemGroupedBackground))
                .clipShape(RoundedRectangle(cornerRadius: 16))

            VStack(alignment: .leading, spacing: 5) {
                Text(pokemon.displayName)
                    .font(.headline)
                    .foregroundStyle(.primary)
                Text(pokemon.numberLabel)
                    .font(.subheadline.monospacedDigit())
                    .foregroundStyle(.secondary)
            }
            Spacer(minLength: 0)
        }
        .padding(.vertical, 5)
        .accessibilityElement(children: .combine)
    }
}

/// ЛАБА 6: сигнал офлайн; список и ранее открытые карточки берём из Core Data.
struct NetworkBanner: View {
    var body: some View {
        Label("Нет соединения. Доступны ранее сохранённые данные.",
              systemImage: "wifi.slash")
            .font(.footnote)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 16)
            .padding(.vertical, 11)
            .foregroundStyle(Color.orange)
            .background(Color.orange.opacity(0.12))
            .accessibilityAddTraits(.isStaticText)
    }
}

/// Единообразная заглушка для пустого состояния и ошибки загрузки.
struct EmptyStateView: View {
    let symbol: String
    let title: String
    let message: String
    var actionTitle: String? = nil
    var action: (() -> Void)? = nil

    var body: some View {
        VStack(spacing: 13) {
            Image(systemName: symbol)
                .font(.system(size: 48))
                .foregroundStyle(.secondary)
            Text(title)
                .font(.title3.bold())
            Text(message)
                .font(.subheadline)
                .multilineTextAlignment(.center)
                .foregroundStyle(.secondary)
            if let actionTitle, let action {
                Button(actionTitle, action: action)
                    .buttonStyle(.borderedProminent)
                    .padding(.top, 7)
            }
        }
        .padding(28)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}
