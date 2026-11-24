import SwiftUI

struct ContentView: View {
    @StateObject private var viewModel = PigDiceGameViewModel()
    @State private var showingRules = false
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    private var scoreColumns: [GridItem] {
        if horizontalSizeClass == .regular {
            return Array(repeating: GridItem(.flexible(), spacing: 12), count: 4)
        }

        return [GridItem(.adaptive(minimum: 140), spacing: 12)]
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    headerCard
                    scoreBoard
                    currentTurnCard
                    controls
                    gameLog
                }
                .padding()
            }
            .background(Color(uiColor: .systemGroupedBackground))
            .navigationTitle("Pig Dice")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button {
                        showingRules = true
                    } label: {
                        Image(systemName: "info.circle")
                    }
                    .accessibilityLabel("Правила игры")
                }
            }
            .sheet(isPresented: $showingRules) {
                RulesView()
            }
        }
    }

    private var headerCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                ZStack {
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .fill(.pink.opacity(0.15))
                        .frame(width: 58, height: 58)

                    Image(systemName: "die.face.5.fill")
                        .font(.system(size: 30, weight: .semibold))
                        .foregroundStyle(.pink)
                }

                VStack(alignment: .leading, spacing: 3) {
                    Text("Свинья")
                        .font(.title2.bold())
                    Text("Текстовая игра из Assignment #1")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }

                Spacer(minLength: 0)
            }

            HStack {
                Label("Цель: \(viewModel.targetScore)", systemImage: "flag.checkered")
                Spacer()
                if let seed = viewModel.seed {
                    Text("seed \(seed)")
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(.secondary)
                }
            }
            .font(.footnote.weight(.medium))

            if let winner = viewModel.winnerText {
                Label(winner, systemImage: "trophy.fill")
                    .font(.headline)
                    .foregroundStyle(.orange)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(12)
                    .background(.orange.opacity(0.12), in: RoundedRectangle(cornerRadius: 12))
            }
        }
        .cardStyle()
    }

    private var scoreBoard: some View {
        VStack(alignment: .leading, spacing: 10) {
            sectionTitle("Игроки", systemImage: "person.3.fill")

            LazyVGrid(columns: scoreColumns, spacing: 12) {
                ForEach(viewModel.players) { player in
                    PlayerScoreCard(player: player, targetScore: viewModel.targetScore)
                }
            }
        }
        .cardStyle()
    }

    private var currentTurnCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            sectionTitle("Текущий шаг", systemImage: "arrow.triangle.2.circlepath")

            VStack(alignment: .leading, spacing: 4) {
                Text("Состояние FSM")
                    .font(.caption)
                    .foregroundStyle(.secondary)

                Text(viewModel.stateTitle)
                    .font(.headline)

                Text(viewModel.gameState.rawValue)
                    .font(.caption.monospaced().weight(.semibold))
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
            }

            Divider()

            HStack(alignment: .firstTextBaseline) {
                VStack(alignment: .leading, spacing: 3) {
                    Text("Текущий игрок")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Text(viewModel.currentPlayerName)
                        .font(.headline)
                }

                Spacer(minLength: 12)

                VStack(alignment: .trailing, spacing: 3) {
                    Text("Сумма хода")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Text("\(viewModel.turnPoints)")
                        .font(.headline.monospacedDigit())
                }
            }

            Divider()

            HStack {
                Label("Последний бросок", systemImage: "die.face.3.fill")
                    .foregroundStyle(.secondary)
                Spacer()
                Text(viewModel.lastRoll.map(String.init) ?? "—")
                    .font(.title2.monospacedDigit().bold())
            }
        }
        .cardStyle()
    }

    @ViewBuilder
    private var controls: some View {
        if horizontalSizeClass == .regular {
            HStack(spacing: 10) {
                controlButtons
            }
        } else {
            VStack(spacing: 10) {
                controlButtons
            }
        }
    }

    @ViewBuilder
    private var controlButtons: some View {
        Button {
            viewModel.newGame()
        } label: {
            Label("Новая игра", systemImage: "arrow.counterclockwise")
                .frame(maxWidth: .infinity)
        }
        .buttonStyle(.bordered)

        Button {
            viewModel.makeNextStep()
        } label: {
            Label("Следующий шаг", systemImage: "forward.fill")
                .frame(maxWidth: .infinity)
        }
        .buttonStyle(.borderedProminent)
        .disabled(!viewModel.canMakeStep)

        Button {
            viewModel.playToEnd()
        } label: {
            Label("Сыграть партию", systemImage: "play.fill")
                .frame(maxWidth: .infinity)
        }
        .buttonStyle(.borderedProminent)
        .tint(.indigo)
        .disabled(!viewModel.canPlayToEnd)
    }

    private var gameLog: some View {
        VStack(alignment: .leading, spacing: 10) {
            sectionTitle("Журнал игры", systemImage: "text.alignleft")

            if viewModel.logLines.isEmpty {
                Text("События партии появятся здесь.")
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
            } else {
                LazyVStack(alignment: .leading, spacing: 8) {
                    ForEach(Array(viewModel.logLines.enumerated()), id: \.offset) { index, line in
                        HStack(alignment: .top, spacing: 8) {
                            Text("\(index + 1)")
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(.secondary)
                                .frame(width: 26, alignment: .trailing)

                            Text(line)
                                .font(.callout)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                    }
                }
            }
        }
        .cardStyle()
    }

    private func sectionTitle(_ title: String, systemImage: String) -> some View {
        Label(title, systemImage: systemImage)
            .font(.headline)
    }
}

private struct PlayerScoreCard: View {
    let player: PlayerScoreViewData
    let targetScore: Int

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(player.name)
                    .font(.headline)
                Spacer()
                if player.isCurrent {
                    Image(systemName: "location.fill")
                        .font(.caption)
                        .foregroundStyle(.blue)
                }
            }

            Text("\(player.score)")
                .font(.system(size: 30, weight: .bold, design: .rounded))
                .monospacedDigit()

            ProgressView(
                value: Double(min(player.score, targetScore)),
                total: Double(targetScore)
            )
            .tint(player.isCurrent ? .blue : .accentColor)

            Text("Ходов: \(player.turns)")
                .font(.caption)
                .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(
            player.isCurrent ? Color.blue.opacity(0.10) : Color(uiColor: .secondarySystemGroupedBackground),
            in: RoundedRectangle(cornerRadius: 16, style: .continuous)
        )
        .overlay {
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .stroke(player.isCurrent ? Color.blue.opacity(0.55) : Color.clear, lineWidth: 1.5)
        }
    }
}

private struct RulesView: View {
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text("Правила «Свиньи»")
                        .font(.title2.bold())

                    RuleRow(number: "1", text: "Используется одна шестигранная кость. Цель — набрать 100 очков.")
                    RuleRow(number: "2", text: "Перед партией все бросают кость; начинает игрок с наименьшим результатом.")
                    RuleRow(number: "3", text: "За ход можно бросать несколько раз. Значения 2–6 прибавляются к временной сумме хода.")
                    RuleRow(number: "4", text: "Если выпала 1, вся временная сумма текущего хода сгорает, и ход заканчивается.")
                    RuleRow(number: "5", text: "Игрок может остановиться (HOLD) и сохранить сумму хода в общий счёт.")
                    RuleRow(number: "6", text: "После достижения 100+ игра завершает круг так, чтобы у игроков было одинаковое число ходов.")

                    Text("В этой лабораторной стратегии игроков автоматические, как и в Assignment #1. Интерфейс показывает текстовый ход игры и состояние FSM.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .padding(.top, 6)
                }
                .padding()
            }
            .navigationTitle("Правила")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Готово") {
                        dismiss()
                    }
                }
            }
        }
    }
}

private struct RuleRow: View {
    let number: String
    let text: String

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Text(number)
                .font(.headline.monospacedDigit())
                .frame(width: 30, height: 30)
                .background(.blue.opacity(0.12), in: Circle())

            Text(text)
                .font(.body)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

private extension View {
    func cardStyle() -> some View {
        self
            .padding(16)
            .background(Color(uiColor: .systemBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
            .overlay {
                RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .stroke(Color.primary.opacity(0.06), lineWidth: 1)
            }
    }
}

struct ContentView_Previews: PreviewProvider {
    static var previews: some View {
        ContentView()
    }
}
