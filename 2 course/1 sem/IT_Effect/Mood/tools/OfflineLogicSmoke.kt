// Run with kotlinc on a computer without Android SDK; this is a smoke test only.
// Actual Gradle unit tests remain in app/src/test; this does not replace them.
import ru.moodatlas.data.InsightLogic
import ru.moodatlas.data.MoodLogic
import ru.moodatlas.data.MonthTotals
import ru.moodatlas.data.TagRules
import ru.moodatlas.data.TagInsights
import ru.moodatlas.security.BackupCodec
import ru.moodatlas.security.BackupPassphrasePolicy
import ru.moodatlas.security.PinPolicy
import java.time.LocalDate
import java.time.YearMonth
import javax.crypto.AEADBadTagException

fun main() {
    var passed = 0
    fun verify(title: String, condition: Boolean) {
        check(condition) { title }
        println("PASS $title")
        passed++
    }
    verify("tags normalized", MoodLogic.tagsCsv(" #ДОМ, работа; дом, ") == "дом,работа")
    verify("tags limited", MoodLogic.tags("а,б,в,г,д,е,ж,з,и,а").size == 8)
    verify("RU/EN tags", TagRules.normalizedName(" Work ") == "work" && TagRules.normalizedName(" УЧЁБА ") == "учёба")
    verify("tag delimiters", TagRules.validName("отдых") && !TagRules.validName("a,b"))
    verify("emoji choices", "📚" in TagRules.emojis && "🎮" in TagRules.emojis)
    verify("tones", listOf(-1,0,1).all(MoodLogic::validTone) && !MoodLogic.validTone(2))
    verify("mood labels", MoodLogic.toneText(-1) == "Негативное" && MoodLogic.toneText(1) == "Позитивное")
    verify("Monday", MoodLogic.startOfWeek(LocalDate.of(2026,10,25)) == LocalDate.of(2026,10,19))
    verify("leap month", MoodLogic.monthDays(YearMonth.of(2028,2)).size == 29)
    verify("empty totals", MonthTotals(0,0,0,0).predominant == null)
    verify("average", MoodLogic.average(listOf(1,1,0,0)) == 0.5)
    verify("search bound", MoodLogic.safeSearch("x".repeat(150)).length == 80)
    val phrase = "correct horse battery staple".toCharArray()
    val clear = "Секрет: сегодня счастлив".toByteArray()
    val encrypted = BackupCodec.encrypt(clear, phrase)
    verify("backup round-trip", BackupCodec.decrypt(encrypted, phrase).contentEquals(clear))
    encrypted[encrypted.lastIndex] = (encrypted.last().toInt() xor 1).toByte()
    val rejected = try { BackupCodec.decrypt(encrypted,phrase); false } catch (_: AEADBadTagException) { true }
    verify("backup tampering rejected", rejected)
    verify("backup requires phrase confirmation", BackupPassphrasePolicy.matches("правильный-пароль", "правильный-пароль"))
    verify("backup rejects mismatch", !BackupPassphrasePolicy.matches("правильный-пароль", "другой-пароль"))
    verify("backup rejects short or blank phrases", !BackupPassphrasePolicy.valid("1234567") && !BackupPassphrasePolicy.valid("        "))
    verify("six digit PIN validation", PinPolicy.valid("123456") && !PinPolicy.valid("12a456") && !PinPolicy.valid("12345"))
    verify("lockout on fifth failure", PinPolicy.lockoutMillis(4) == 0L && PinPolicy.lockoutMillis(5) == 30_000L)
    verify("empty monthly coverage", InsightLogic.percentage(0, 0) == 0)
    verify("monthly coverage", InsightLogic.percentage(3, 4) == 75)
    verify("multiple entries day counted only once in streak", InsightLogic.longestStreak(
        listOf("2026-10-03", "2026-10-04", "2026-10-04", "2026-10-05", "2026-10-09")) == 3)
    verify("mood bands", InsightLogic.moodLabel(-0.7) == "Преимущественно негативное")
    verify("tag analytics counts one tag only once per entry",
        TagInsights.top(listOf("учёба,дом", "дом,дом", "")).first() == ("дом" to 2))
    verify("tag analytics sort equal counts consistently",
        TagInsights.top(listOf("beta,alpha")).map { it.first } == listOf("alpha", "beta"))
    verify("tag analytics cap to five",
        TagInsights.top(listOf("a,b,c,d,e,f,g")).size == 5)
    println("$passed/$passed offline Kotlin smoke checks passed")
}
