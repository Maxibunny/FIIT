import Foundation

// MARK: - Dice game

/// Игра, использующая кубик.
public protocol DiceGame: Game {
    var dice: Dice { get }
}

/// Delegate для событий кубика.
public protocol DiceGameDelegate: GameDelegate {
    func game(_ game: DiceGame, didRoll diceRoll: Int)
}

extension DiceGameDelegate {
    public func game(_ game: DiceGame, didRoll diceRoll: Int) {}
}
