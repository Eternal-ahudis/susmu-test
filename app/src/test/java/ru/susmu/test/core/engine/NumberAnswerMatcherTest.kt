package ru.susmu.test.core.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.susmu.test.core.model.NumberRange

class NumberAnswerMatcherTest {

    private val matcher = NumberAnswerMatcher()

    @Test
    fun `unifies comma and dot decimal separators and whitespace`() {
        val commaResult = matcher.match(" 36,6 ", NumberRange.exact(36.6))
        assertTrue(commaResult.isMatch)
        assertEquals(36.6, commaResult.parsedValue)

        val dotResult = matcher.match("36.6", NumberRange.exact(36.6))
        assertTrue(dotResult.isMatch)
        assertEquals(36.6, dotResult.parsedValue)

        val spacedResult = matcher.match("1 250,5", NumberRange.exact(1250.5))
        assertTrue(spacedResult.isMatch)
        assertEquals(1250.5, spacedResult.parsedValue)
    }

    @Test
    fun `supports inclusive min to max range and rejects outside values`() {
        val range = NumberRange.between(70.0, 120.0)

        assertTrue(matcher.match("70", range).isMatch)
        assertTrue(matcher.match("98,5", range).isMatch)
        assertTrue(matcher.match("120.0", range).isMatch)
        assertFalse(matcher.match("69.9", range).isMatch)
        assertFalse(matcher.match("120,1", range).isMatch)
    }

    @Test
    fun `rejects non-numeric and NaN inputs`() {
        val range = NumberRange.between(0.0, 10.0)

        val text = matcher.match("норма", range)
        assertFalse(text.isMatch)
        assertNull(text.parsedValue)

        val nan = matcher.match("NaN", range)
        assertFalse(nan.isMatch)
        assertNull(nan.parsedValue)
    }
}
