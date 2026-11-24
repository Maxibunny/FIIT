import Foundation

// MARK: - Finite State Machine (FSM)

/// Все состояния конечного автомата игры.
///
/// Переходы:
/// INITIAL -> DETERMINE_START -> TURN_START -> ROLL -> DECIDE
///                                  ^          |        |
///                                  |          |        +-> ROLL
///                                  |          +-> TURN_END (если выпала 1)
///                                  +------------- TURN_END
/// TURN_END -> TURN_START или GAME_END
public enum PigGameState: String {
    case initial = "INIT"
    case determineStart = "DETERMINE_START"
    case turnStart = "TURN_START"
    case roll = "ROLL"
    case decide = "DECIDE"
    case turnEnd = "TURN_END"
    case gameEnd = "GAME_END"
}

// MARK: - Observer pattern

/// События, которые публикует игра своим observers.
/// Это отдельный от delegate механизм: observers может быть несколько одновременно.
public enum PigGameEvent {
    case gameStarted
    case stateChanged(from: PigGameState, to: PigGameState)
    case starterRoll(playerName: String, value: Int)
    case starterTie(playerNames: [String], value: Int)
    case starterChosen(playerName: String, value: Int)
    case turnStarted(playerName: String, totalScore: Int)
    case diceRolled(playerName: String, value: Int, rollNumber: Int, turnPoints: Int)
    case busted(playerName: String)
    case decision(playerName: String, decision: TurnDecision, threshold: Int)
    case turnEnded(playerName: String, bankedPoints: Int, totalScore: Int, turnsTaken: Int)
    case finalRoundStarted(playerName: String)
    case gameEnded(winnerNames: [String], winningScore: Int)
}

/// Observer получает все события игры.
public protocol PigGameObserver: AnyObject {
    func game(_ game: PigDiceGame, didEmit event: PigGameEvent)
}

/// Weak-wrapper нужен, чтобы массив observers НЕ удерживал их навсегда.
/// Это демонстрирует работу ARC и предотвращает retain cycle.
private final class WeakPigGameObserver {
    weak var value: PigGameObserver?

    init(_ value: PigGameObserver) {
        self.value = value
    }
}

// MARK: - Delegate

/// Специализированный delegate Pig Dice.
/// Он объединяет delegate-протоколы из базовой архитектуры и добавляет события Pig Dice.
public protocol PigDiceGameDelegate: MultiplayerGameDelegate, TurnbasedGameDelegate, DiceGameDelegate {
    func game(_ game: PigDiceGame, didChangeState state: PigGameState)
    func game(_ game: PigDiceGame, player: Player, didRollForStart value: Int)
    func game(_ game: PigDiceGame, didTieForStart players: [Player], value: Int)
    func game(_ game: PigDiceGame, didChooseStarter player: Player, value: Int)
    func game(_ game: PigDiceGame, player: Player, didRoll value: Int, rollNumber: Int, turnPoints: Int)
    func game(_ game: PigDiceGame, playerDidBust player: Player)
    func game(_ game: PigDiceGame, player: Player, madeDecision decision: TurnDecision, threshold: Int)
    func game(_ game: PigDiceGame, player: Player, bankedPoints: Int)
    func game(_ game: PigDiceGame, didStartFinalRoundBecauseOf player: Player)
    func game(_ game: PigDiceGame, didFinishWith winners: [Player], score: Int)
}

extension PigDiceGameDelegate {
    public func game(_ game: PigDiceGame, didChangeState state: PigGameState) {}
    public func game(_ game: PigDiceGame, player: Player, didRollForStart value: Int) {}
    public func game(_ game: PigDiceGame, didTieForStart players: [Player], value: Int) {}
    public func game(_ game: PigDiceGame, didChooseStarter player: Player, value: Int) {}
    public func game(_ game: PigDiceGame, player: Player, didRoll value: Int, rollNumber: Int, turnPoints: Int) {}
    public func game(_ game: PigDiceGame, playerDidBust player: Player) {}
    public func game(_ game: PigDiceGame, player: Player, madeDecision decision: TurnDecision, threshold: Int) {}
    public func game(_ game: PigDiceGame, player: Player, bankedPoints: Int) {}
    public func game(_ game: PigDiceGame, didStartFinalRoundBecauseOf player: Player) {}
    public func game(_ game: PigDiceGame, didFinishWith winners: [Player], score: Int) {}
}

// MARK: - Pig Dice game

/// Основной объект игры "Свинья".
///
/// Важные архитектурные идеи:
/// 1. Dice, Player и Strategy — отдельные объекты со своим поведением.
/// 2. Поведение описано через protocols.
/// 3. Ход игры задаёт явный FSM через PigGameState.
/// 4. Delegate сообщает одному объекту о событиях.
/// 5. Observer pattern позволяет подписать несколько независимых наблюдателей.
public final class PigDiceGame: DiceGame, MultiplayerGame, TurnbasedGame {
    public let name = "Pig Dice (Свинья)"
    public let dice: Dice
    public let targetScore: Int

    /// weak предотвращает цикл: game -> delegate -> game.
    public weak var delegate: PigDiceGameDelegate?

    private var pigPlayers: [PigPlayer] = []
    private var observers: [WeakPigGameObserver] = []

    private(set) public var state: PigGameState = .initial
    private(set) public var currentPlayerIndex: Int = 0
    private(set) public var turnPoints: Int = 0
    private(set) public var rollNumberInTurn: Int = 0
    private(set) public var finalRound = false

    private var completedTurns = 0

    public init(
        dice: Dice,
        targetScore: Int = 100
    ) {
        precondition(targetScore > 0)

        self.dice = dice
        self.targetScore = targetScore
    }

    // MARK: MultiplayerGame

    public var players: [Player] {
        pigPlayers.map { $0 as Player }
    }

    public func join(player: Player) {
        guard let pigPlayer = player as? PigPlayer else {
            preconditionFailure("PigDiceGame принимает только PigPlayer")
        }

        pigPlayers.append(pigPlayer)
        delegate?.player(player, didJoinTheGame: self)
    }

    // MARK: Observer management

    public func addObserver(_ observer: PigGameObserver) {
        removeReleasedObservers()

        let alreadyAdded = observers.contains { $0.value === observer }
        if !alreadyAdded {
            observers.append(WeakPigGameObserver(observer))
        }
    }

    public func removeObserver(_ observer: PigGameObserver) {
        observers.removeAll { item in
            item.value == nil || item.value === observer
        }
    }

    private func removeReleasedObservers() {
        observers.removeAll { $0.value == nil }
    }

    private func notify(_ event: PigGameEvent) {
        removeReleasedObservers()
        observers.forEach { $0.value?.game(self, didEmit: event) }
    }

    // MARK: TurnbasedGame

    public var turns: Int {
        completedTurns
    }

    public var hasEnded: Bool {
        state == .gameEnd
    }

    /// Подготавливает новую автоматическую игровую сессию.
    public func start() {
        precondition(pigPlayers.count >= 2, "Для игры нужны минимум два игрока")

        pigPlayers.forEach {
            $0.score = 0
            $0.turnsTaken = 0
        }

        currentPlayerIndex = 0
        turnPoints = 0
        rollNumberInTurn = 0
        finalRound = false
        completedTurns = 0
        state = .initial

        delegate?.gameDidStart(self)
        notify(.gameStarted)
    }

    /// В этой реализации makeTurn() = ОДИН переход FSM, а не целый ход игрока.
    /// Это делает конечный автомат явным и легко проверяемым на защите.
    public func makeTurn() {
        switch state {
        case .initial:
            transition(to: .determineStart)

        case .determineStart:
            determineStartingPlayer()

        case .turnStart:
            beginCurrentPlayerTurn()

        case .roll:
            performRoll()

        case .decide:
            makeAutomaticDecision()

        case .turnEnd:
            finishCurrentPlayerTurn()

        case .gameEnd:
            break
        }
    }

    public func end() {
        // В указанном тексте правил сказано, что все должны получить одинаковое
        // число ходов, но отдельно не описано, как разрешить ситуацию, когда после
        // последнего выравнивающего круга 100+ набрали несколько игроков.
        // Для однозначного результата после равного числа ходов берём максимальный
        // итоговый счёт; одинаковый максимум считаем ничьёй.
        let highestScore = pigPlayers.map(\.score).max() ?? 0
        let winners = pigPlayers.filter { $0.score == highestScore }
        let winnerNames = winners.map(\.name)

        delegate?.game(self, didFinishWith: winners.map { $0 as Player }, score: highestScore)
        notify(.gameEnded(winnerNames: winnerNames, winningScore: highestScore))
        delegate?.gameDidEnd(self)
    }

    // MARK: FSM implementation

    private var currentPlayer: PigPlayer {
        pigPlayers[currentPlayerIndex]
    }

    private func transition(to newState: PigGameState) {
        let oldState = state
        state = newState

        delegate?.game(self, didChangeState: newState)
        notify(.stateChanged(from: oldState, to: newState))
    }

    /// По правилу все игроки бросают кубик, а начинает игрок с минимальным результатом.
    ///
    /// На указанной странице правил не описано, что делать при одинаковом минимуме.
    /// Чтобы не отдавать преимущество игроку только из-за его позиции в массиве,
    /// при ничьей минимальный бросок повторяют ТОЛЬКО игроки, разделившие минимум.
    /// Это техническое разрешение ничьей; основные правила игры оно не меняет.
    private func determineStartingPlayer() {
        var candidates = pigPlayers

        while candidates.count > 1 {
            var rolls: [(player: PigPlayer, value: Int)] = []

            for player in candidates {
                let value = dice.roll()
                rolls.append((player, value))

                delegate?.game(self, didRoll: value)
                delegate?.game(self, player: player, didRollForStart: value)
                notify(.starterRoll(playerName: player.name, value: value))
            }

            guard let minimum = rolls.map(\.value).min() else {
                transition(to: .gameEnd)
                return
            }

            let tiedForMinimum = rolls
                .filter { $0.value == minimum }
                .map(\.player)

            if tiedForMinimum.count == 1, let starter = tiedForMinimum.first {
                currentPlayerIndex = pigPlayers.firstIndex { $0 === starter } ?? 0

                delegate?.game(self, didChooseStarter: starter, value: minimum)
                notify(.starterChosen(playerName: starter.name, value: minimum))
                transition(to: .turnStart)
                return
            }

            let tiedPlayers = tiedForMinimum.map { $0 as Player }
            delegate?.game(self, didTieForStart: tiedPlayers, value: minimum)
            notify(.starterTie(
                playerNames: tiedForMinimum.map(\.name),
                value: minimum
            ))

            candidates = tiedForMinimum
        }
    }

    private func beginCurrentPlayerTurn() {
        // В правилах нет ограничения на количество ходов или бросков.
        // Поэтому партия завершается только по правилу достижения цели и
        // выравнивания количества ходов у всех игроков.
        turnPoints = 0
        rollNumberInTurn = 0
        currentPlayer.strategy.beginTurn()

        delegate?.gameDidStartTurn(self)
        delegate?.playerDidStartTurn(currentPlayer)
        notify(.turnStarted(playerName: currentPlayer.name, totalScore: currentPlayer.score))

        transition(to: .roll)
    }

    private func performRoll() {
        let value = dice.roll()
        rollNumberInTurn += 1

        if value == 1 {
            // Главное правило Pig: единица сжигает ВСЕ очки текущего хода.
            turnPoints = 0
        } else {
            turnPoints += value
        }

        delegate?.game(self, didRoll: value)
        delegate?.game(
            self,
            player: currentPlayer,
            didRoll: value,
            rollNumber: rollNumberInTurn,
            turnPoints: turnPoints
        )

        notify(.diceRolled(
            playerName: currentPlayer.name,
            value: value,
            rollNumber: rollNumberInTurn,
            turnPoints: turnPoints
        ))

        if value == 1 {
            delegate?.game(self, playerDidBust: currentPlayer)
            notify(.busted(playerName: currentPlayer.name))
            transition(to: .turnEnd)
        } else {
            transition(to: .decide)
        }
    }

    private func makeAutomaticDecision() {
        let decision = currentPlayer.strategy.decide(
            totalScore: currentPlayer.score,
            turnPoints: turnPoints,
            targetScore: targetScore
        )

        let threshold = currentPlayer.strategy.currentThreshold

        delegate?.game(
            self,
            player: currentPlayer,
            madeDecision: decision,
            threshold: threshold
        )
        notify(.decision(
            playerName: currentPlayer.name,
            decision: decision,
            threshold: threshold
        ))

        switch decision {
        case .rollAgain:
            transition(to: .roll)
        case .hold:
            transition(to: .turnEnd)
        }
    }

    private func finishCurrentPlayerTurn() {
        let player = currentPlayer

        // Если игрок выбросил 1, turnPoints уже равен 0.
        player.score += turnPoints
        player.turnsTaken += 1
        completedTurns += 1

        delegate?.game(self, player: player, bankedPoints: turnPoints)
        delegate?.playerDidEndTurn(player)
        delegate?.gameDidEndTurn(self)

        notify(.turnEnded(
            playerName: player.name,
            bankedPoints: turnPoints,
            totalScore: player.score,
            turnsTaken: player.turnsTaken
        ))

        // Когда кто-то достигает цели, остальные игроки должны получить
        // возможность завершить круг, чтобы число ходов у всех стало одинаковым.
        if !finalRound && player.score >= targetScore {
            finalRound = true
            delegate?.game(self, didStartFinalRoundBecauseOf: player)
            notify(.finalRoundStarted(playerName: player.name))
        }

        // Исправление исходной Kotlin-версии:
        // там сравнивались только players[0] и players[1], хотя игроков было 4.
        // Здесь правило работает для ЛЮБОГО количества игроков.
        if finalRound && allPlayersHaveEqualTurnCount() {
            transition(to: .gameEnd)
            return
        }

        currentPlayerIndex = (currentPlayerIndex + 1) % pigPlayers.count
        transition(to: .turnStart)
    }

    private func allPlayersHaveEqualTurnCount() -> Bool {
        guard let firstCount = pigPlayers.first?.turnsTaken else {
            return true
        }

        return pigPlayers.allSatisfy { $0.turnsTaken == firstCount }
    }
}
