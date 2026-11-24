import Foundation

// MARK: - Multiplayer game

/// Игра, в которой участвуют несколько игроков.
public protocol MultiplayerGame: Game {
    var players: [Player] { get }
    func join(player: Player)
}

/// Delegate многопользовательской игры.
public protocol MultiplayerGameDelegate: GameDelegate {
    func player(_ player: Player, didJoinTheGame game: MultiplayerGame)
}

extension MultiplayerGameDelegate {
    public func player(_ player: Player, didJoinTheGame game: MultiplayerGame) {}
}
