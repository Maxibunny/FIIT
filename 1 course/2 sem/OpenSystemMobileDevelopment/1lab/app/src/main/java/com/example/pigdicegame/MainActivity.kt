package com.example.pigdicegame

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.pigdicegame.ui.theme.PigDiceGameTheme
import kotlin.random.Random

private const val TAG = "gamelog"

private enum class State {
    INIT,             // стартовая инициализация
    DETERMINE_START,  // определяем, кто начинает (минимальный бросок)
    TURN_START,       // начало хода игрока (обнуление суммы хода)
    ROLL,             // бросок кубика
    DECIDE,           // решение: продолжать бросать или “провести” (hold)
    TURN_END,         // конец хода: перенос очков хода в общий счёт
    GAME_END          // конец игры
}

private data class Player(val name: String)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // UI: описание/правила игры
        setContent {
            PigDiceGameTheme {
                GameInfoScreen()
            }
        }

        // Запускаем сессию 1 раз при первом старте Activity
        if (savedInstanceState == null) {
            runPigDiceSession()
        }
    }

    @Composable
    private fun GameInfoScreen() {
        val description = "Используется только одна игральная кость, количество игроков не ограничено."
        val rules = "Цель игры — бросая кость, набрать 100 очков. " +
                "Перед игрой все игроки бросают кость, первым начинает тот, у кого выпало наименьшее значение. " +
                "Ход представляет собой серию бросков и заключается в следующем: игрок бросает кость неограниченное число раз и суммирует выпадающие значения. " +
                "Однако если выпадает единица, вся сумма, набранная за ход, аннулируется и ход переходит к следующему игроку. " +
                "Игрок может завершить свой ход в любой момент. Все игроки имеют право на одинаковое количество ходов."

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Свинья (игра в кости)",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            InfoCard(
                title = "Описание",
                body = description
            )

            InfoCard(
                title = "Правила игры",
                body = rules
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "Журнал партии смотри в Logcat (tag: $TAG)",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
    }

    @Composable
    private fun InfoCard(title: String, body: String) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }

    private fun runPigDiceSession() {
        val seed = System.currentTimeMillis()
        val rng = Random(seed)

        val players: List<Player> = listOf(Player("Алиса"), Player("Ваня"), Player("Даша"), Player("Макс"))

        // Коллекции Map: общий счёт и количество ходов каждого игрока
        val totalScore: MutableMap<Player, Int> = players.associateWith { 0 }.toMutableMap()
        val turnsTaken: MutableMap<Player, Int> = players.associateWith { 0 }.toMutableMap()

        // Лог в памяти (коллекция List) — пригодится для статистики/groupBy
        val sessionLog: MutableList<String> = mutableListOf()

        fun log(msg: String) {
            sessionLog += msg
            Log.d(TAG, msg)
        }

        fun rollDice(): Int = rng.nextInt(1, 7)

        val winScore = 100
        val maxTurnsPerPlayer = 35

        var state = State.INIT
        var currentIndex = 0
        var turnPoints = 0
        var rollNumberInTurn = 0
        var lastRoll = 0

        // “равное число ходов”: если кто-то добрал 100, второй получает последний ход
        var finalRound = false

        // ---- START LOG ----
        log("Начало новой игры Pig Dice (seed=$seed)")
        log("======")

        while (state != State.GAME_END) {
            when (state) {

                State.INIT -> state = State.DETERMINE_START

                State.DETERMINE_START -> {

                    log("Все игроки бросают кость для определения первого хода:")

                    val startRolls = mutableMapOf<Player, Int>()

                    players.forEach { player ->
                        val roll = rollDice()
                        startRolls[player] = roll
                        log("${player.name} бросил кость -> выпало: $roll")
                    }

                    val minValue = startRolls.values.minOrNull() ?: 1
                    val starter = startRolls.filterValues { it == minValue }.keys.first()

                    currentIndex = players.indexOf(starter)

                    log("Наименьшее значение: $minValue")
                    log("Игрок ${starter.name} начинает игру!")
                    log("======================================")

                    state = State.TURN_START
                }

                State.TURN_START -> {
                    val p = players[currentIndex]

                    if ((turnsTaken[p] ?: 0) >= maxTurnsPerPlayer) {
                        log("${p.name} достиг максимальных ходов. ($maxTurnsPerPlayer). Заканчиваем игру.")
                        state = State.GAME_END
                        continue
                    }

                    turnPoints = 0
                    rollNumberInTurn = 0
                    log("------")
                    log("${p.name} начало хода. Общее количество очков: ${totalScore[p]}")
                    state = State.ROLL
                }

                State.ROLL -> {
                    val p = players[currentIndex]

                    lastRoll = rollDice()
                    rollNumberInTurn++

                    if (lastRoll == 1) {
                        turnPoints = 0
                        log("${p.name}")
                        log("  Бросок $rollNumberInTurn -> выпало: $lastRoll -> сумма хода: $turnPoints")
                        log("  Выпала 1! Очки за ход сгорают.")
                        state = State.TURN_END
                    } else {
                        turnPoints += lastRoll
                        log("${p.name}")
                        log("  Бросок $rollNumberInTurn -> выпало: $lastRoll -> сумма хода: $turnPoints")
                        state = State.DECIDE
                    }
                }

                State.DECIDE -> {
                    val p = players[currentIndex]
                    val total = totalScore[p] ?: 0

                    // 3) Простая стратегия без ИИ: держим если можем выиграть,
                    // иначе держим при достижении порога 18..26 (уникально каждый ход)
                    // игрок сам решает, когда остановиться (hold) и забрать очки хода,
                    // чтобы не рисковать выбросить 1 и потерять всё за ход.
                    val threshold = rng.nextInt(18, 27)  // это целевое число очков за текущий ход, при достижении которого игрок “решает остановиться”.
                                                                       // nextInt(18, 27) делает этот порог случайным каждый ход ⇒ партия уникальная и поведение “не всегда одинаковое”.
                    val canWinNow = (total + turnPoints) >= winScore // если уже можно добрать до 100, то держим сразу, даже если порог не достигнут.
                    val willHold = canWinNow || (turnPoints >= threshold)

                    if (willHold) {
                        log("${p.name} решает провести (порог=$threshold).")
                        state = State.TURN_END
                    } else {
                        log("${p.name} решает сделать еще один бросок (порог=$threshold).")
                        state = State.ROLL
                    }
                }

                State.TURN_END -> {
                    val p = players[currentIndex]

                    totalScore[p] = (totalScore[p] ?: 0) + turnPoints
                    turnsTaken[p] = (turnsTaken[p] ?: 0) + 1

                    log("${p.name} оканчиваем ход. Ходов: $turnPoints. Счет: ${totalScore[p]}")

                    // Победа + финальный раунд для равного числа ходов
                    if (!finalRound && (totalScore[p] ?: 0) >= winScore) {
                        finalRound = true
                        log("${p.name} достиг $winScore+! Финальный раунд: другой игрок получает один последний ход.")
                    } else if (finalRound) {
                        val a = players[0]
                        val b = players[1]
                        if ((turnsTaken[a] ?: 0) == (turnsTaken[b] ?: 0)) {
                            state = State.GAME_END
                            continue
                        }
                    }

                    currentIndex = (currentIndex + 1) % players.size
                    state = State.TURN_START
                }

                State.GAME_END -> Unit
            }
        }

        // ---- END LOG ----
        log("======")
        log("Игра окончена.")
        players.forEach { p ->
            log("${p.name}: счет=${totalScore[p]}, ходов=${turnsTaken[p]}")
        }
        val winner = players.maxBy { totalScore[it] ?: 0 }
        log("Победитель ${winner.name} с ${totalScore[winner]} очками.")

        // Коллекции + группировка лога
        log("======")
        log("Статистика игровой сессии:")
        val grouped = sessionLog.groupBy { line ->
            when {
                line.contains("начинаем ход") -> "TURN_START"
                line.contains(": бросок ") -> "ROLL"
                line.contains("решает провести") -> "HOLD"
                line.contains("решает провести") -> "HOLD"
                line.contains("решает бросить снова") -> "DECISION_ROLL"
                line.contains("окончание хода") -> "TURN_END"
                else -> "OTHER"
            }
        }
        grouped.entries
            .sortedByDescending { it.value.size }
            .forEach { (k, v) -> log("$k: ${v.size} линии") }
    }
}