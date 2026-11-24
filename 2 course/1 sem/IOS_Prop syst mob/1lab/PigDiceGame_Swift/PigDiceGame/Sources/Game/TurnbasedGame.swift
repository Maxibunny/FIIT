import Foundation

// MARK: - Turn-based game

/// Протокол пошаговой игры.
public protocol TurnbasedGame: Game {
    var turns: Int { get }
    var hasEnded: Bool { get }

    func start()
    func makeTurn()
    func end()
}

/// Delegate пошаговой игры.
public protocol TurnbasedGameDelegate: GameDelegate {
    func gameDidStartTurn(_ game: TurnbasedGame)
    func gameDidEndTurn(_ game: TurnbasedGame)
    func playerDidStartTurn(_ player: Player)
    func playerDidEndTurn(_ player: Player)
}

extension TurnbasedGameDelegate {
    public func gameDidStartTurn(_ game: TurnbasedGame) {}
    public func gameDidEndTurn(_ game: TurnbasedGame) {}
    public func playerDidStartTurn(_ player: Player) {}
    public func playerDidEndTurn(_ player: Player) {}
}

/// Общий алгоритм запуска пошаговой игры.
/// PigDiceGame реализует makeTurn() как ОДИН переход конечного автомата (FSM).
/// Поэтому цикл ниже последовательно прогоняет состояния до GAME_END.
extension TurnbasedGame {
    public func play() {
        start()

        while !hasEnded {
            makeTurn()
        }

        end()
    }
}
