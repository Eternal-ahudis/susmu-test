package ru.susmu.test.core.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TextAnswerMatcherTest {

    private val matcher = TextAnswerMatcher()

    @Test
    fun `normalizes whitespace, case, punctuation, and yo to e`() {
        val result = matcher.match(
            studentInput = "   Жёлтый   КОСТНЫЙ   мозг!  ",
            correctAnswers = listOf("желтый костный мозг")
        )
        assertTrue(result.isMatch)
        assertEquals(TextMatchType.EXACT, result.matchType)
        assertFalse(result.needsManualReview)
    }

    @Test
    fun `replaces latin visual lookalikes with cyrillic when reference is cyrillic`() {
        // В слове "Аорта" латинские A, o, p, a; в "сердце" латинские c, e, p, e
        val res1 = matcher.match(
            studentInput = "Aopтa",
            correctAnswers = listOf("аорта")
        )
        assertTrue(res1.isMatch)
        assertEquals(TextMatchType.EXACT, res1.matchType)

        val res2 = matcher.match(
            studentInput = "ceрдцe",
            correctAnswers = listOf("сердце")
        )
        assertTrue(res2.isMatch)
        assertEquals(TextMatchType.EXACT, res2.matchType)
    }

    @Test
    fun `replaces cyrillic visual lookalikes with latin when reference is latin`() {
        // Латинское слово "atp" введено русскими 'а', 'т', 'р'
        val result = matcher.match(
            studentInput = "атр",
            correctAnswers = listOf("atp")
        )
        assertTrue(result.isMatch)
        assertEquals(TextMatchType.EXACT, result.matchType)
    }

    @Test
    fun `matches russian inflections and grammatical cases via snowball stemmer`() {
        val result = matcher.match(
            studentInput = "артериальной гипертензией",
            correctAnswers = listOf("артериальная гипертензия")
        )
        assertTrue(result.isMatch)
        assertEquals(TextMatchType.STEMMED, result.matchType)
        assertFalse(result.needsManualReview)
    }

    @Test
    fun `matches built-in medical abbreviations in both directions`() {
        val abbrToFull = matcher.match(
            studentInput = "АД",
            correctAnswers = listOf("артериальное давление")
        )
        assertTrue(abbrToFull.isMatch)
        assertEquals(TextMatchType.MEDICAL_SYNONYM, abbrToFull.matchType)
        assertFalse(abbrToFull.needsManualReview)

        val fullToAbbr = matcher.match(
            studentInput = "электрокардиография",
            correctAnswers = listOf("ЭКГ")
        )
        assertTrue(fullToAbbr.isMatch)
        assertEquals(TextMatchType.MEDICAL_SYNONYM, fullToAbbr.matchType)
    }

    @Test
    fun `flags autoSynonyms match with yellow needsManualReview flag`() {
        val result = matcher.match(
            studentInput = "высокое давление",
            correctAnswers = listOf("артериальная гипертензия"),
            autoSynonyms = listOf("высокое давление")
        )
        assertTrue(result.isMatch)
        assertEquals(TextMatchType.AUTO_SYNONYM, result.matchType)
        assertTrue(result.needsManualReview)
    }

    @Test
    fun `enforces Damerau-Levenshtein typo thresholds by reference length`() {
        // Длина 1-4: 0 ошибок допустимо (вена -> веан не проходит)
        val shortWord = matcher.match("веан", listOf("вена"))
        assertFalse(shortWord.isMatch)

        // Длина 5-8: 1 ошибка допустима ("аорта" = 5 символов, перестановка "аотра" -> 1 ошибка по Дамерау-Левенштейну)
        val medium1 = matcher.match("аотра", listOf("аорта"))
        assertTrue(medium1.isMatch)
        assertEquals(TextMatchType.TYPO_TOLERANT, medium1.matchType)
        assertEquals(1, medium1.editDistance)
        assertTrue(medium1.needsManualReview) // на границе порога (1 из 1)

        // Длина 5-8: 2 ошибки отклоняются и помечаются на проверку (граница + 1)
        val medium2 = matcher.match("аоула", listOf("аорта"))
        assertFalse(medium2.isMatch)
        assertTrue(medium2.needsManualReview)

        // Длина 9+: 1 ошибка (уверенно внутри порога 2, без флага) и 2 ошибки (на границе, с флагом)
        val long1 = matcher.match("гемоглабин", listOf("гемоглобин"))
        assertTrue(long1.isMatch)
        assertEquals(1, long1.editDistance)
        assertFalse(long1.needsManualReview)

        val long2 = matcher.match("гимаглобин", listOf("гемоглобин"))
        assertTrue(long2.isMatch)
        assertEquals(2, long2.editDistance)
        assertTrue(long2.needsManualReview)

        // Отключённый allowTypos запрещает опечатки
        val typosDisabled = matcher.match("гемоглабин", listOf("гемоглобин"), allowTypos = false)
        assertFalse(typosDisabled.isMatch)
    }
}
