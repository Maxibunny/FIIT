import Foundation

/// Поведение объекта, который умеет выдавать случайные числа.
public protocol RandomNumberGenerating: AnyObject {
    var seed: Int { get }
    func random() -> Double
    func nextInt(in range: ClosedRange<Int>) -> Int
}

/// Простой линейный конгруэнтный генератор.
/// Он похож на генератор из учебного примера SnakesAndLadders.
/// Наличие seed удобно: по нему можно понимать, какая игровая сессия была запущена.
public final class LinearCongruentialGenerator: RandomNumberGenerating {
    public let seed: Int

    private var lastRandom: Double
    private let m = 139_968.0
    private let a = 3_877.0
    private let c = 29_573.0

    public init(seed: Int = Int(Date().timeIntervalSince1970 * 1_000)) {
        self.seed = seed
        self.lastRandom = Double(abs(seed) % Int(m))
    }

    public func random() -> Double {
        lastRandom = (lastRandom * a + c).truncatingRemainder(dividingBy: m)
        return lastRandom / m
    }

    public func nextInt(in range: ClosedRange<Int>) -> Int {
        let count = range.upperBound - range.lowerBound + 1
        return range.lowerBound + Int(random() * Double(count))
    }
}

/// Отдельный игровой объект — шестигранный кубик.
public final class Dice {
    public let sides: Int
    private let generator: RandomNumberGenerating

    public init(sides: Int, generator: RandomNumberGenerating) {
        precondition(sides > 1, "У кубика должно быть минимум две грани")
        self.sides = sides
        self.generator = generator
    }

    public func roll() -> Int {
        generator.nextInt(in: 1...sides)
    }
}
