package ru.susmu.test.core.engine

import ru.susmu.test.core.model.NumberRange
import kotlin.math.abs

/**
 * Результат проверки числового ответа.
 */
data class NumberMatchResult(
    val isMatch: Boolean,
    val parsedValue: Double? = null
)

/**
 * Проверяет числовые ответы с унификацией запятой и точки, пробелов и диапазона `min..max`.
 */
class NumberAnswerMatcher {

    fun parseNumber(rawInput: String): Double? {
        val normalized = rawInput
            .trim()
            .replace("\u00A0", "")
            .replace(" ", "")
            .replace(',', '.')
            .replace('−', '-')
        if (normalized.isEmpty()) return null
        val value = normalized.toDoubleOrNull() ?: return null
        return if (value.isFinite()) value else null
    }

    fun match(studentInput: String, expectedRange: NumberRange?): NumberMatchResult {
        if (expectedRange == null) {
            return NumberMatchResult(isMatch = false, parsedValue = null)
        }
        val parsed = parseNumber(studentInput)
            ?: return NumberMatchResult(isMatch = false, parsedValue = null)

        val min = expectedRange.min
        val max = expectedRange.max
        if (min == null && max == null) {
            return NumberMatchResult(isMatch = false, parsedValue = parsed)
        }

        val matches = when {
            min != null && max != null && abs(min - max) <= EPSILON -> abs(parsed - min) <= EPSILON
            else -> {
                val meetsMin = min == null || parsed >= min - EPSILON
                val meetsMax = max == null || parsed <= max + EPSILON
                meetsMin && meetsMax
            }
        }

        return NumberMatchResult(isMatch = matches, parsedValue = parsed)
    }

    private companion object {
        const val EPSILON = 1e-9
    }
}
