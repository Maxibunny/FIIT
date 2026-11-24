import Foundation
import Combine

struct PlayerScoreViewData: Identifiable {
    let id: String
    let name: String
    let score: Int
    let turns: Int
    let isCurrent: Bool
}

final class PigDiceGameViewModel: ObservableObject, PigDiceGameDelegate {
    @Published private(set) var players: [PlayerScoreViewData] = []
    @Published private(set) var logLines: [String] = []
    @Published private(set) var gameState = PigGameState.initial
    @Published private(set) var currentPlayerName = "—"
    @Published private(set) var turnPoints = 0
    @Published private(set) var lastRoll: Int?
    @Published private(set) var seed: Int?
    @Published private(set) var winnerText: String?
    @Published private(set) var isStarted = false
    @Published private(set) var isFinished = false

    private var game: PigDiceGame?
    private var generator: LinearCongruentialGenerator?
    private var didFinalizeGame = false

    let targetScore = 100

    var stateTitle: String {
        switch gameState {
        case .initial: return "Подготовка"
        case .determineStart: return "Выбор первого игрока"
        case .turnStart: return "Начало хода"
        case .roll: return "Бросок кости"
        case .decide: return "Решение игрока"
        case .turnEnd: return "Завершение хода"
        case .gameEnd: return "Игра окончена"
        }
    }

    var canMakeStep: Bool {
        isStarted && !isFinished
    }

    var canPlayToEnd: Bool {
        isStarted && !isFinished
    }

    init() {
        newGame()
    }

    func newGame() {
        let generator = LinearCongruentialGenerator()
        let dice = Dice(sides: 6, generator: generator)
        let game = PigDiceGame(dice: dice, targetScore: targetScore)

        game.delegate = self

        for name in ["Алиса", "Ваня", "Даша", "Макс"] {
            let strategy = RandomThresholdStrategy(generator: generator)
            game.join(player: PigPlayer(name: name, strategy: strategy))
        }

        self.generator = generator
        self.game = game
        didFinalizeGame = false
        isStarted = true
        isFinished = false
        winnerText = nil
        lastRoll = nil
        logLines = []
        seed = generator.seed

        game.start()
        // First FSM transition: INIT -> DETERMINE_START.
        // This leaves the app ready for the user's first visible step.
        game.makeTurn()
        synchronizeFromGame()
    }

    func makeNextStep() {
        guard let game, !game.hasEnded else { return }
        game.makeTurn()
        finalizeIfNeeded()
        synchronizeFromGame()
    }

    func playToEnd() {
        guard let game, !game.hasEnded else { return }

        while !game.hasEnded {
            game.makeTurn()
        }

        finalizeIfNeeded()
        synchronizeFromGame()
    }

    private func finalizeIfNeeded() {
        guard let game, game.hasEnded, !didFinalizeGame else { return }
        didFinalizeGame = true
        game.end()
        isFinished = true
    }

    private func synchronizeFromGame() {
        guard let game else { return }

        gameState = game.state
        turnPoints = game.turnPoints
        isFinished = game.hasEnded

        let hasActivePlayer = game.state != .initial
            && game.state != .determineStart
            && game.state != .gameEnd
            && game.players.indices.contains(game.currentPlayerIndex)

        if hasActivePlayer {
            currentPlayerName = game.players[game.currentPlayerIndex].name
        } else if game.state == .determineStart {
            currentPlayerName = "Определяется…"
        } else {
            currentPlayerName = "—"
        }

        players = game.players.enumerated().map { index, player in
            PlayerScoreViewData(
                id: player.name,
                name: player.name,
                score: player.score,
                turns: player.turnsTaken,
                isCurrent: hasActivePlayer && index == game.currentPlayerIndex
            )
        }
    }

    private func appendLog(_ text: String) {
        logLines.append(text)
    }

    // MARK: - GameDelegate

    func gameDidStart(_ game: Game) {
        appendLog("Новая игра: \(game.name)")
        appendLog("Цель — набрать не менее \(targetScore) очков.")
    }

    func gameDidEnd(_ game: Game) {
        appendLog("Игра завершена.")
    }

    // MARK: - PigDiceGameDelegate

    func game(_ game: PigDiceGame, didChangeState state: PigGameState) {
        gameState = state
    }

    func game(_ game: PigDiceGame, player: Player, didRollForStart value: Int) {
        lastRoll = value
        appendLog("\(player.name) бросает для старта: \(value)")
    }

    func game(_ game: PigDiceGame, didTieForStart players: [Player], value: Int) {
        let names = players.map(\.name).joined(separator: ", ")
        appendLog("Ничья за минимум \(value): \(names). Переброс.")
    }

    func game(_ game: PigDiceGame, didChooseStarter player: Player, value: Int) {
        appendLog("Первым ходит \(player.name) — минимальный бросок \(value).")
    }

    func playerDidStartTurn(_ player: Player) {
        appendLog("— \(player.name) начинает ход (счёт \(player.score)).")
    }

    func game(
        _ game: PigDiceGame,
        player: Player,
        didRoll value: Int,
        rollNumber: Int,
        turnPoints: Int
    ) {
        lastRoll = value
        appendLog("\(player.name): бросок #\(rollNumber) → \(value), сумма хода \(turnPoints).")
    }

    func game(_ game: PigDiceGame, playerDidBust player: Player) {
        appendLog("Выпала 1 — очки \(player.name) за этот ход сгорают.")
    }

    func game(
        _ game: PigDiceGame,
        player: Player,
        madeDecision decision: TurnDecision,
        threshold: Int
    ) {
        switch decision {
        case .rollAgain:
            appendLog("\(player.name) решает бросать ещё (порог \(threshold)).")
        case .hold:
            appendLog("\(player.name) делает HOLD (порог \(threshold)).")
        }
    }

    func game(_ game: PigDiceGame, player: Player, bankedPoints: Int) {
        appendLog("\(player.name) сохраняет \(bankedPoints) очк.; всего \(player.score).")
    }

    func game(_ game: PigDiceGame, didStartFinalRoundBecauseOf player: Player) {
        appendLog("\(player.name) достиг цели. Завершаем круг до равного числа ходов.")
    }

    func game(_ game: PigDiceGame, didFinishWith winners: [Player], score: Int) {
        if winners.count == 1, let winner = winners.first {
            winnerText = "Победитель: \(winner.name) — \(score) очков"
            appendLog("Победитель: \(winner.name) с результатом \(score).")
        } else {
            let names = winners.map(\.name).joined(separator: ", ")
            winnerText = "Ничья: \(names) — \(score) очков"
            appendLog("Ничья: \(names), результат \(score).")
        }
    }
}
