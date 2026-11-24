import Foundation

/// Простая автоматическая стратегия — сложного AI здесь нет, что соответствует заданию.
///
/// В начале каждого хода выбирается случайный порог 18...26 очков.
/// Пока сумма хода меньше порога, игрок рискует и бросает снова.
/// Если порог достигнут или текущих очков уже хватает для победы — делает hold.
public final class RandomThresholdStrategy: TurnStrategy {
    private let generator: RandomNumberGenerating
    private let thresholdRange: ClosedRange<Int>

    public private(set) var currentThreshold: Int

    public init(
        generator: RandomNumberGenerating,
        thresholdRange: ClosedRange<Int> = 18...26
    ) {
        self.generator = generator
        self.thresholdRange = thresholdRange
        self.currentThreshold = thresholdRange.lowerBound
    }

    public func beginTurn() {
        currentThreshold = generator.nextInt(in: thresholdRange)
    }

    public func decide(totalScore: Int, turnPoints: Int, targetScore: Int) -> TurnDecision {
        let canWinNow = totalScore + turnPoints >= targetScore

        if canWinNow || turnPoints >= currentThreshold {
            return .hold
        }

        return .rollAgain
    }
}
