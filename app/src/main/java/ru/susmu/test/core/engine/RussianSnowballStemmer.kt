package ru.susmu.test.core.engine

/**
 * Чистая оффлайн-реализация алгоритма Snowball (Porter2) для русского языка.
 * Автоматически отсекает окончания существительных, прилагательных, причастий и глаголов
 * с учётом падежей, рода и числа.
 */
class RussianSnowballStemmer {

    fun stem(word: String): String {
        val normalized = word.lowercase().replace('ё', 'е').trim()
        if (normalized.length < 2) return normalized

        val rvStart = findRvStart(normalized)
        if (rvStart >= normalized.length) return normalized

        val r1Start = findRegionStart(normalized, 0)
        val r2Start = findRegionStart(normalized, r1Start)

        var current = normalized

        // Шаг 1: PERFECTIVE GERUND или (REFLEXIVE + ADJECTIVAL / VERB / NOUN)
        val afterGerund = removePerfectiveGerund(current, rvStart)
        if (afterGerund != null) {
            current = afterGerund
        } else {
            current = removeSuffixInRegion(current, rvStart, REFLEXIVE) ?: current
            val afterAdj = removeAdjectival(current, rvStart)
            if (afterAdj != null) {
                current = afterAdj
            } else {
                val afterVerb = removeVerb(current, rvStart)
                if (afterVerb != null) {
                    current = afterVerb
                } else {
                    val afterNoun = removeSuffixInRegion(current, rvStart, NOUN)
                    if (afterNoun != null) {
                        current = afterNoun
                    }
                }
            }
        }

        // Шаг 2: удаление конечной 'и' в RV
        if (current.length > rvStart && current.endsWith('и')) {
            current = current.dropLast(1)
        }

        // Шаг 3: удаление деривационного суффикса в R2
        if (current.length > r2Start) {
            val afterDerivational = removeSuffixInRegion(current, r2Start, DERIVATIONAL)
            if (afterDerivational != null) {
                current = afterDerivational
            }
        }

        // Шаг 4: упрощение 'нн' -> 'н', удаление превосходной степени или мягкого знака
        if (current.length > rvStart) {
            val afterUndouble = undoubleN(current, rvStart)
            if (afterUndouble != null) {
                current = afterUndouble
            } else {
                val afterSuper = removeSuffixInRegion(current, rvStart, SUPERLATIVE)
                if (afterSuper != null) {
                    current = undoubleN(afterSuper, rvStart) ?: afterSuper
                } else if (current.endsWith('ь') && current.length - 1 >= rvStart) {
                    current = current.dropLast(1)
                }
            }
        }

        return current
    }

    fun stemPhrase(phrase: String): String {
        val cleaned = phrase
            .lowercase()
            .replace('ё', 'е')
            .replace(NON_WORD_REGEX, " ")
            .trim()
        if (cleaned.isEmpty()) return ""

        return cleaned
            .split(WHITESPACE_REGEX)
            .filter { it.isNotBlank() }
            .joinToString(" ") { stem(it) }
    }

    private fun isVowel(ch: Char): Boolean = ch in VOWELS

    private fun findRvStart(word: String): Int {
        for (i in word.indices) {
            if (isVowel(word[i])) {
                return i + 1
            }
        }
        return word.length
    }

    private fun findRegionStart(word: String, fromIndex: Int): Int {
        var seenVowel = false
        for (i in fromIndex until word.length) {
            val vowel = isVowel(word[i])
            if (vowel) {
                seenVowel = true
            } else if (seenVowel) {
                return i + 1
            }
        }
        return word.length
    }

    private fun removePerfectiveGerund(word: String, rvStart: Int): String? {
        removeSuffixInRegion(word, rvStart, PERFECTIVE_GERUND_GROUP_2)?.let { return it }
        return removeGroup1Suffix(word, rvStart, PERFECTIVE_GERUND_GROUP_1)
    }

    private fun removeAdjectival(word: String, rvStart: Int): String? {
        val withoutAdj = removeSuffixInRegion(word, rvStart, ADJECTIVE) ?: return null
        removeSuffixInRegion(withoutAdj, rvStart, PARTICIPLE_GROUP_2)?.let { return it }
        removeGroup1Suffix(withoutAdj, rvStart, PARTICIPLE_GROUP_1)?.let { return it }
        return withoutAdj
    }

    private fun removeVerb(word: String, rvStart: Int): String? {
        removeSuffixInRegion(word, rvStart, VERB_GROUP_2)?.let { return it }
        return removeGroup1Suffix(word, rvStart, VERB_GROUP_1)
    }

    private fun removeGroup1Suffix(word: String, regionStart: Int, suffixes: List<String>): String? {
        for (suffix in suffixes) {
            val cutIndex = word.length - suffix.length
            if (cutIndex >= regionStart && word.endsWith(suffix)) {
                if (cutIndex > 0 && (word[cutIndex - 1] == 'а' || word[cutIndex - 1] == 'я')) {
                    return word.substring(0, cutIndex)
                }
            }
        }
        return null
    }

    private fun removeSuffixInRegion(word: String, regionStart: Int, suffixes: List<String>): String? {
        for (suffix in suffixes) {
            val cutIndex = word.length - suffix.length
            if (cutIndex >= regionStart && word.endsWith(suffix)) {
                return word.substring(0, cutIndex)
            }
        }
        return null
    }

    private fun undoubleN(word: String, rvStart: Int): String? {
        if (word.length - 2 >= rvStart && word.endsWith("нн")) {
            return word.dropLast(1)
        }
        return null
    }

    private companion object {
        const val VOWELS = "аеиоуыэюя"
        val NON_WORD_REGEX = Regex("[^\\p{L}\\p{Nd}\\s-]+")
        val WHITESPACE_REGEX = Regex("\\s+")

        // Все списки отсортированы по убыванию длины (longest match first)
        val PERFECTIVE_GERUND_GROUP_1 = listOf("вшись", "вши", "в")
        val PERFECTIVE_GERUND_GROUP_2 = listOf("ившись", "ывшись", "ивши", "ывши", "ив", "ыв")

        val REFLEXIVE = listOf("ся", "сь")

        val ADJECTIVE = listOf(
            "ими", "ыми", "его", "ого", "ему", "ому",
            "ее", "ие", "ые", "ое", "ей", "ий", "ый", "ой",
            "ем", "им", "ым", "ом", "их", "ых", "ую", "юю",
            "ая", "яя", "ою", "ею"
        )

        val PARTICIPLE_GROUP_1 = listOf("ем", "нн", "вш", "ющ", "щ")
        val PARTICIPLE_GROUP_2 = listOf("ивш", "ывш", "ующ")

        val VERB_GROUP_1 = listOf(
            "ете", "йте", "ешь", "нно",
            "ла", "на", "ли", "ем", "ло", "но", "ет", "ют", "ны", "ть",
            "й", "л", "н"
        )

        val VERB_GROUP_2 = listOf(
            "ейте", "уйте", "ила", "ыла", "ена", "ите", "или", "ыли",
            "ило", "ыло", "ено", "ует", "уют", "ены", "ить", "ыть", "ишь",
            "ей", "уй", "ил", "ыл", "им", "ым", "ен", "ят", "ит", "ыт", "ую",
            "ю"
        )

        val NOUN = listOf(
            "иями", "ями", "ами", "иям", "ием", "иях",
            "еи", "ии", "ией", "ей", "ой", "ий", "ям", "ем", "ам", "ом",
            "ах", "ях", "ию", "ью", "ия", "ья", "ев", "ов", "ие", "ье",
            "а", "е", "и", "й", "о", "у", "ы", "ь", "ю", "я"
        )

        val DERIVATIONAL = listOf("ость", "ост")
        val SUPERLATIVE = listOf("ейше", "ейш")
    }
}
