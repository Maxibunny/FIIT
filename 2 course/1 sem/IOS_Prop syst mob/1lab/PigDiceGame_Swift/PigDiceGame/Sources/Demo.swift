import Foundation

/// Создаёт и полностью автоматически проводит одну игровую сессию.
/// Никакого пользовательского ввода нет — это прямо соответствует заданию.
public func runPigDiceDemo() {
    // Один генератор используется и кубиком, и стратегиями игроков,
    // как один общий источник случайности в исходной Kotlin-версии.
    let random = LinearCongruentialGenerator()
    let dice = Dice(sides: 6, generator: random)

    let game = PigDiceGame(
        dice: dice,
        targetScore: 100
    )

    // Delegate: один основной получатель событий, отвечающий за консольный журнал.
    let tracker = PigDiceGameTracker()
    game.delegate = tracker

    // Observer: дополнительный независимый подписчик, собирающий статистику.
    // Он хранится в локальной переменной сильно, потому что сама игра держит observers weak.
    let statistics = SessionStatisticsObserver()
    game.addObserver(statistics)

    // 4 игрока > минимальных 2 из задания.
    // У каждого есть отдельный объект стратегии.
    for name in ["Алиса", "Ваня", "Даша", "Макс"] {
        let strategy = RandomThresholdStrategy(generator: random)
        let player = PigPlayer(name: name, strategy: strategy)
        game.join(player: player)
    }

    print("Seed игровой сессии: \(random.seed)")
    game.play()
    statistics.printSummary(for: game.players)
}
