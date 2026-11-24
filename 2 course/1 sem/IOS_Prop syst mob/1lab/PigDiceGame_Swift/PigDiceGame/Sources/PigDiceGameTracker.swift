import Foundation

/// Console tracker — конкретная реализация Delegate.
/// Он ничего не решает за игру: только получает события и печатает журнал.
public final class PigDiceGameTracker: PigDiceGameDelegate {
    public init() {}

    public func gameDidStart(_ game: Game) {
        print("Начало новой игры \(game.name)")
        print("======")
        print("Все игроки бросают кость для определения первого хода:")
    }

    public func game(_ game: PigDiceGame, player: Player, didRollForStart value: Int) {
        print("\(player.name) бросил кость -> выпало: \(value)")
    }

    public func game(_ game: PigDiceGame, didTieForStart players: [Player], value: Int) {
        let names = players.map(\.name).joined(separator: ", ")
        print("Ничья за минимальное значение \(value): \(names).")
        print("Эти игроки перебрасывают кость, чтобы однозначно определить первого.")
    }

    public func game(_ game: PigDiceGame, didChooseStarter player: Player, value: Int) {
        print("Наименьшее значение: \(value)")
        print("Игрок \(player.name) начинает игру!")
        print("======================================")
    }

    public func playerDidStartTurn(_ player: Player) {
        print("------")
        print("\(player.name) начинает ход. Общий счёт: \(player.score)")
    }

    public func game(
        _ game: PigDiceGame,
        player: Player,
        didRoll value: Int,
        rollNumber: Int,
        turnPoints: Int
    ) {
        print("\(player.name)")
        print("  Бросок \(rollNumber) -> выпало: \(value) -> сумма хода: \(turnPoints)")
    }

    public func game(_ game: PigDiceGame, playerDidBust player: Player) {
        print("  Выпала 1! Очки за ход сгорают.")
    }

    public func game(
        _ game: PigDiceGame,
        player: Player,
        madeDecision decision: TurnDecision,
        threshold: Int
    ) {
        switch decision {
        case .rollAgain:
            print("\(player.name) решает сделать ещё один бросок (порог=\(threshold)).")
        case .hold:
            print("\(player.name) решает завершить ход / hold (порог=\(threshold)).")
        }
    }

    public func game(_ game: PigDiceGame, player: Player, bankedPoints: Int) {
        print("\(player.name) заканчивает ход. Набрано за ход: \(bankedPoints). Счёт: \(player.score)")
    }

    public func game(_ game: PigDiceGame, didStartFinalRoundBecauseOf player: Player) {
        print("\(player.name) достиг \(game.targetScore)+ очков!")
        print("Финальный круг: остальные игроки завершают круг до равного числа ходов.")
    }

    public func game(_ game: PigDiceGame, didFinishWith winners: [Player], score: Int) {
        print("======")
        print("Игра окончена.")

        for player in game.players {
            print("\(player.name): счёт=\(player.score), ходов=\(player.turnsTaken)")
        }

        if winners.count == 1, let winner = winners.first {
            print("Победитель: \(winner.name) с \(score) очками.")
        } else {
            let names = winners.map(\.name).joined(separator: ", ")
            print("Ничья между: \(names). Результат: \(score) очков.")
        }
    }
}

/// Второй независимый слушатель — Observer.
/// Он не печатает ход игры, а собирает статистику по событиям.
public final class SessionStatisticsObserver: PigGameObserver {
    private var rollsByPlayer: [String: Int] = [:]
    private var bustsByPlayer: [String: Int] = [:]
    private var holdsByPlayer: [String: Int] = [:]
    private var stateTransitions = 0

    public init() {}

    public func game(_ game: PigDiceGame, didEmit event: PigGameEvent) {
        switch event {
        case .stateChanged:
            stateTransitions += 1

        case let .diceRolled(playerName, _, _, _):
            rollsByPlayer[playerName, default: 0] += 1

        case let .busted(playerName):
            bustsByPlayer[playerName, default: 0] += 1

        case let .decision(playerName, decision, _):
            if decision == .hold {
                holdsByPlayer[playerName, default: 0] += 1
            }

        default:
            break
        }
    }

    public func printSummary(for players: [Player]) {
        print("======")
        print("Статистика игровой сессии (Observer):")
        print("Переходов FSM: \(stateTransitions)")

        for player in players {
            let rolls = rollsByPlayer[player.name, default: 0]
            let busts = bustsByPlayer[player.name, default: 0]
            let holds = holdsByPlayer[player.name, default: 0]
            print("\(player.name): бросков=\(rolls), единиц=\(busts), hold=\(holds)")
        }
    }
}
