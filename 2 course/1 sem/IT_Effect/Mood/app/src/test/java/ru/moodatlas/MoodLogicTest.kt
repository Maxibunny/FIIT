package ru.moodatlas

import org.junit.Assert.*
import org.junit.Test
import ru.moodatlas.data.MoodLogic
import ru.moodatlas.data.InsightLogic
import ru.moodatlas.data.MonthTotals
import ru.moodatlas.data.TagRules
import ru.moodatlas.security.BackupCodec
import ru.moodatlas.security.BackupPassphrasePolicy
import ru.moodatlas.security.PinPolicy
import java.time.LocalDate
import java.time.YearMonth

class MoodLogicTest {
    @Test fun `month streak counts consecutive dates not number of entries`() {
        assertEquals(0, InsightLogic.longestStreak(emptyList()))
        assertEquals(3, InsightLogic.longestStreak(listOf(
            "2026-10-05", "2026-10-03", "2026-10-04", "2026-10-05", "2026-10-10")))
        assertEquals(1, InsightLogic.longestStreak(listOf("2026-10-01", "2026-10-03")))
    }
    @Test fun `percentages handle empty months without division by zero`() {
        assertEquals(0, InsightLogic.percentage(0, 0))
        assertEquals(25, InsightLogic.percentage(1, 4))
        assertEquals(100, InsightLogic.percentage(3, 3))
    }
    @Test fun `average monthly mood has explicit bands`() {
        assertEquals("Преимущественно нейтральное", InsightLogic.moodLabel(0.0))
        assertEquals("Преимущественно позитивное", InsightLogic.moodLabel(0.4))
        assertEquals("Преимущественно негативное", InsightLogic.moodLabel(-0.4))
    }
    @Test fun `app PIN accepts exactly six ASCII digits`() {
        assertTrue(PinPolicy.valid("123456"))
        assertFalse(PinPolicy.valid("12345"))
        assertFalse(PinPolicy.valid("1234567"))
        assertFalse(PinPolicy.valid("12a456"))
        assertFalse(PinPolicy.valid("１２３４５６"))
    }
    @Test fun `PIN brute force policy locks on fifth failure`() {
        assertEquals(0L, PinPolicy.lockoutMillis(4))
        assertEquals(30000L, PinPolicy.lockoutMillis(5))
        assertEquals(30000L, PinPolicy.lockoutMillis(10))
    }

    @Test fun `tags are normalized and deduplicated`() {
        assertEquals("дом,работа", MoodLogic.tagsCsv(" #ДОМ, работа; дом, "))
    }
    @Test fun `tag names handle Russian and English and disallow CSV delimiters`() {
        assertEquals("учёба", TagRules.normalizedName(" УЧЁБА "))
        assertEquals("work", TagRules.normalizedName(" Work "))
        assertTrue(TagRules.validName("🎓 школа"))
        assertFalse(TagRules.validName("a,b"))
        assertFalse(TagRules.validName(""))
    }
    @Test fun `tag emoji choices include customary symbols`() {
        assertTrue("📚" in TagRules.emojis)
        assertTrue("🎮" in TagRules.emojis)
    }
    @Test fun `tone enum accepts only minus one zero plus one`() {
        assertTrue(MoodLogic.validTone(-1)); assertTrue(MoodLogic.validTone(0))
        assertTrue(MoodLogic.validTone(1)); assertFalse(MoodLogic.validTone(2))
    }
    @Test fun `week starts on Monday even for Sunday`() {
        assertEquals(LocalDate.of(2026, 10, 19), MoodLogic.startOfWeek(LocalDate.of(2026, 10, 25)))
    }
    @Test fun `leap year month contains 29 days`() {
        assertEquals(29, MoodLogic.monthDays(YearMonth.of(2028, 2)).size)
    }
    @Test fun `empty month has no leading mood`() {
        assertNull(MonthTotals(0, 0, 0, 0).predominant)
    }
    @Test fun `average empty and nonempty`() {
        assertEquals(0.0, MoodLogic.average(emptyList()), 0.001)
        assertEquals(0.5, MoodLogic.average(listOf(1, 1, 0, 0)), 0.001)
    }
    @Test fun `search text is trimmed and bounded`() {
        assertEquals("чай", MoodLogic.safeSearch("  чай  "))
        assertEquals(80, MoodLogic.safeSearch("x".repeat(150)).length)
    }
    @Test fun `tags cannot exceed eight and do not repeat`() {
        val tags = MoodLogic.tags("один, два, три, четыре, пять, шесть, семь, восемь, девять, один")
        assertEquals(8, tags.size)
        assertEquals(tags.size, tags.distinct().size)
    }
    @Test fun `daily mood text maps all three labels`() {
        assertEquals("Негативное", MoodLogic.toneText(-1))
        assertEquals("Нейтральное", MoodLogic.toneText(0))
        assertEquals("Позитивное", MoodLogic.toneText(1))
    }
    @Test fun `backup export demands matching confirmation`() {
        assertTrue(BackupPassphrasePolicy.matches("correct-horse", "correct-horse"))
        assertFalse(BackupPassphrasePolicy.matches("correct-horse", "wrong-phrase"))
        assertFalse(BackupPassphrasePolicy.matches("1234567", "1234567"))
        assertFalse(BackupPassphrasePolicy.valid("        "))
    }
    @Test fun `backup wrong password fails before exposing data`() {
        val encrypted = BackupCodec.encrypt("важная запись".toByteArray(), "правильный-пароль".toCharArray())
        try {
            BackupCodec.decrypt(encrypted, "неверный-пароль".toCharArray())
            fail("Backup must reject the wrong password")
        } catch (_: javax.crypto.AEADBadTagException) { /* expected */ }
    }
    @Test fun `backup encryption roundtrip and tamper detection`() {
        val password = "correct horse battery staple".toCharArray()
        val original = "Секрет: сегодня счастлив".toByteArray()
        val ciphertext = BackupCodec.encrypt(original, password)
        assertFalse(ciphertext.contentEquals(original))
        assertArrayEquals(original, BackupCodec.decrypt(ciphertext, password))
        ciphertext[ciphertext.lastIndex] = (ciphertext.last().toInt() xor 1).toByte()
        try { BackupCodec.decrypt(ciphertext, password); fail("GCM must reject modified ciphertext") }
        catch (_: javax.crypto.AEADBadTagException) { /* correct */ }
    }
    @Test fun `tag statistics ignore duplicates inside one entry`() {
        val top = ru.moodatlas.data.TagInsights.top(listOf("дом,работа", "дом,дом,спорт", ""))
        assertEquals("дом" to 2, top.first())
        assertTrue(top.contains("работа" to 1))
        assertEquals(3, top.size)
    }
    @Test fun `tag statistics sort equal counts by name`() {
        assertEquals(listOf("alpha", "beta"),
            ru.moodatlas.data.TagInsights.top(listOf("beta,alpha")).map { it.first })
    }
    @Test fun `tag statistics cap output to five`() {
        assertEquals(5, ru.moodatlas.data.TagInsights.top(listOf("a,b,c,d,e,f,g")).size)
    }
    @Test fun `all stored moods remain in signed minus one to one range`() {
        val scores = listOf(-1, 0, 1)
        assertEquals(0.0, MoodLogic.average(scores), 0.0001)
        assertTrue(scores.all(MoodLogic::validTone))
    }
}
