import Foundation

/// Общий интерфейс игрока.
/// Игрок имеет имя, общий счёт и количество уже завершённых ходов.
public protocol Player: AnyObject {
    var name: String { get }
    var score: Int { get set }
    var turnsTaken: Int { get set }
}

/// Решение игрока после успешного броска.
public enum TurnDecision: String {
    case rollAgain = "бросить ещё раз"
    case hold = "завершить ход (hold)"
}

/// Стратегия отвечает только за принятие решения "roll / hold".
/// Это отдельный игровой объект со своим поведением.
public protocol TurnStrategy: AnyObject {
    var currentThreshold: Int { get }

    /// Вызывается один раз в начале нового хода.
    func beginTurn()

    /// Возвращает решение игрока для текущей ситуации.
    func decide(totalScore: Int, turnPoints: Int, targetScore: Int) -> TurnDecision
}

/// Конкретный игрок игры Pig Dice.
public final class PigPlayer: Player {
    public let name: String
    public var score: Int = 0
    public var turnsTaken: Int = 0
    public let strategy: TurnStrategy

    public init(name: String, strategy: TurnStrategy) {
        self.name = name
        self.strategy = strategy
    }
}
