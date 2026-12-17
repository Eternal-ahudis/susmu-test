package ru.susmu.test.core.engine

import kotlin.math.min

/**
 * Способ сопоставления текстового ответа.
 */
enum class TextMatchType {
    EXACT,
    STEMMED,
    MEDICAL_SYNONYM,
    AUTO_SYNONYM,
    TYPO_TOLERANT,
    NO_MATCH
}

/**
 * Результат проверки открытого текстового ответа.
 */
data class TextMatchResult(
    val isMatch: Boolean,
    val matchType: TextMatchType,
    val needsManualReview: Boolean = false,
    val matchedReference: String? = null,
    val editDistance: Int = 0
)

/**
 * Интеллектуальный сопоставитель текстовых ответов с поддержкой:
 * 1) нормализации (trim, схлопывание пробелов, lowercase, `ё -> е`, латинские/кириллические двойники),
 * 2) стемминга Snowball,
 * 3) оффлайн-словаря частых медицинских сокращений + `autoSynonyms`,
 * 4) расстояния Дамерау-Левенштейна (1-4: 0 ошибок; 5-8: 1 ошибка; 9+: до 2 ошибок)
 *    и выставлением жёлтого флага [TextMatchResult.needsManualReview] на границе порога или при автосинонимах.
 */
class TextAnswerMatcher(
    private val stemmer: RussianSnowballStemmer = RussianSnowballStemmer()
) {

    fun match(
        studentInput: String,
        correctAnswers: List<String>,
        autoSynonyms: List<String> = emptyList(),
        allowTypos: Boolean = true
    ): TextMatchResult {
        val validReferences = correctAnswers.filter { it.isNotBlank() }
        if (studentInput.isBlank() || validReferences.isEmpty()) {
            return TextMatchResult(isMatch = false, matchType = TextMatchType.NO_MATCH)
        }

        // 1. Точное совпадение (после нормализации с учётом алфавита эталона)
        for (reference in validReferences) {
            val normInput = normalizeForReference(studentInput, reference)
            val normRef = normalizeBase(reference)
            if (normInput == normRef) {
                return TextMatchResult(
                    isMatch = true,
                    matchType = TextMatchType.EXACT,
                    needsManualReview = false,
                    matchedReference = reference,
                    editDistance = 0
                )
            }
        }

        // 2. Совпадение по стеммеру Snowball (учёт падежей, рода и числа)
        for (reference in validReferences) {
            val normInput = normalizeForReference(studentInput, reference)
            val normRef = normalizeBase(reference)
            if (stemmer.stemPhrase(normInput) == stemmer.stemPhrase(normRef) &&
                stemmer.stemPhrase(normRef).isNotEmpty()
            ) {
                return TextMatchResult(
                    isMatch = true,
                    matchType = TextMatchType.STEMMED,
                    needsManualReview = false,
                    matchedReference = reference,
                    editDistance = 0
                )
            }
        }

        // 3а. Встроенный оффлайн-словарь частых медицинских сокращений (двунаправленный)
        for (reference in validReferences) {
            val normInput = normalizeForReference(studentInput, reference)
            val normRef = normalizeBase(reference)
            if (matchesMedicalDictionary(normInput, normRef)) {
                return TextMatchResult(
                    isMatch = true,
                    matchType = TextMatchType.MEDICAL_SYNONYM,
                    needsManualReview = false,
                    matchedReference = reference,
                    editDistance = 0
                )
            }
        }

        // 3б. Автоматические синонимы (autoSynonyms) — засчитываем, но отмечаем для проверки преподавателем
        for (synonym in autoSynonyms.filter { it.isNotBlank() }) {
            val normInput = normalizeForReference(studentInput, synonym)
            val normSyn = normalizeBase(synonym)
            val exactOrStem = normInput == normSyn ||
                (stemmer.stemPhrase(normInput) == stemmer.stemPhrase(normSyn) && stemmer.stemPhrase(normSyn).isNotEmpty())
            if (exactOrStem) {
                return TextMatchResult(
                    isMatch = true,
                    matchType = TextMatchType.AUTO_SYNONYM,
                    needsManualReview = true,
                    matchedReference = synonym,
                    editDistance = 0
                )
            }
        }

        // 4. Расстояние Дамерау-Левенштейна (с учётом транспозиций соседних символов)
        var bestRejectedDistance = Int.MAX_VALUE
        var bestRejectedRef: String? = null
        var bestRejectedMaxAllowed = 0

        for (reference in validReferences) {
            val normInput = normalizeForReference(studentInput, reference)
            val normRef = normalizeBase(reference)
            val maxAllowed = maxTyposAllowed(normRef.length)
            val distance = damerauLevenshteinDistance(normInput, normRef)

            if (allowTypos && maxAllowed > 0 && distance <= maxAllowed) {
                val onBoundary = distance == maxAllowed
                return TextMatchResult(
                    isMatch = true,
                    matchType = TextMatchType.TYPO_TOLERANT,
                    needsManualReview = onBoundary,
                    matchedReference = reference,
                    editDistance = distance
                )
            }

            if (distance < bestRejectedDistance) {
                bestRejectedDistance = distance
                bestRejectedRef = reference
                bestRejectedMaxAllowed = maxAllowed
            }
        }

        // Спорный пограничный случай: ответ отклонён с минимальным превышением порога (на 1 ошибку больше допустимого)
        val borderlineRejected = bestRejectedRef != null &&
            normalizeBase(bestRejectedRef).length >= 5 &&
            bestRejectedDistance == bestRejectedMaxAllowed + 1

        return TextMatchResult(
            isMatch = false,
            matchType = TextMatchType.NO_MATCH,
            needsManualReview = borderlineRejected,
            matchedReference = bestRejectedRef,
            editDistance = if (bestRejectedDistance == Int.MAX_VALUE) 0 else bestRejectedDistance
        )
    }

    /**
     * Базовая нормализация строки: trim, схлопывание пробелов, lowercase, `ё -> е`, очистка внешней пунктуации.
     */
    fun normalizeBase(text: String): String {
        return text
            .trim()
            .lowercase()
            .replace('ё', 'е')
            .replace(OUTER_PUNCTUATION_REGEX, "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
    }

    /**
     * Нормализует ввод студента с заменой визуальных букв-двойников в зависимости от алфавита эталона.
     */
    fun normalizeForReference(studentInput: String, reference: String): String {
        val baseInput = normalizeBase(studentInput)
        val baseRef = normalizeBase(reference)

        val refHasCyrillic = baseRef.any { it in 'а'..'я' }
        val refHasLatin = baseRef.any { it in 'a'..'z' }

        return when {
            refHasCyrillic && !refHasLatin -> replaceLookalikes(baseInput, LATIN_TO_CYRILLIC)
            refHasLatin && !refHasCyrillic -> replaceLookalikes(baseInput, CYRILLIC_TO_LATIN)
            else -> baseInput
        }
    }

    /**
     * Максимально допустимое число опечаток по длине эталона:
     * 1–4 символа: 0; 5–8 символов: 1; 9+ символов: 2.
     */
    fun maxTyposAllowed(referenceLength: Int): Int = when {
        referenceLength <= 4 -> 0
        referenceLength <= 8 -> 1
        else -> 2
    }

    /**
     * Расстояние Дамерау-Левенштейна (оптимальное выравнивание строк с поддержкой перестановки двух соседних символов).
     */
    fun damerauLevenshteinDistance(source: String, target: String): Int {
        if (source == target) return 0
        if (source.isEmpty()) return target.length
        if (target.isEmpty()) return source.length

        val m = source.length
        val n = target.length
        val dp = Array(m + 1) { IntArray(n + 1) }

        for (i in 0..m) dp[i][0] = i
        for (j in 0..n) dp[0][j] = j

        for (i in 1..m) {
            for (j in 1..n) {
                val cost = if (source[i - 1] == target[j - 1]) 0 else 1
                var best = min(
                    min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                    dp[i - 1][j - 1] + cost
                )
                if (i > 1 && j > 1 &&
                    source[i - 1] == target[j - 2] &&
                    source[i - 2] == target[j - 1]
                ) {
                    best = min(best, dp[i - 2][j - 2] + 1)
                }
                dp[i][j] = best
            }
        }
        return dp[m][n]
    }

    private fun replaceLookalikes(text: String, mapping: Map<Char, Char>): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            sb.append(mapping[ch] ?: ch)
        }
        return sb.toString()
    }

    private fun matchesMedicalDictionary(normInput: String, normRef: String): Boolean {
        val inputStem = stemmer.stemPhrase(normInput)
        val refStem = stemmer.stemPhrase(normRef)

        return MEDICAL_SYNONYM_GROUPS.any { group ->
            val inputInGroup = group.any { term ->
                val normTerm = normalizeBase(term)
                normTerm == normInput || (stemmer.stemPhrase(normTerm) == inputStem && inputStem.isNotEmpty())
            }
            val refInGroup = group.any { term ->
                val normTerm = normalizeBase(term)
                normTerm == normRef || (stemmer.stemPhrase(normTerm) == refStem && refStem.isNotEmpty())
            }
            inputInGroup && refInGroup
        }
    }

    private companion object {
        val WHITESPACE_REGEX = Regex("\\s+")
        val OUTER_PUNCTUATION_REGEX = Regex("^[\\p{Punct}«»„“”]+|[\\p{Punct}«»„“”]+$")

        val LATIN_TO_CYRILLIC = mapOf(
            'a' to 'а',
            'b' to 'в',
            'c' to 'с',
            'e' to 'е',
            'h' to 'н',
            'k' to 'к',
            'm' to 'м',
            'o' to 'о',
            'p' to 'р',
            't' to 'т',
            'x' to 'х',
            'y' to 'у'
        )

        val CYRILLIC_TO_LATIN = mapOf(
            'а' to 'a',
            'в' to 'b',
            'с' to 'c',
            'е' to 'e',
            'н' to 'h',
            'к' to 'k',
            'м' to 'm',
            'о' to 'o',
            'р' to 'p',
            'т' to 't',
            'х' to 'x',
            'у' to 'y'
        )

        val MEDICAL_SYNONYM_GROUPS = listOf(
            listOf("ад", "артериальное давление"),
            listOf("чсс", "частота сердечных сокращений", "пульс"),
            listOf("чдд", "частота дыхательных движений"),
            listOf("экг", "электрокардиограмма", "электрокардиография"),
            listOf("узи", "ультразвуковое исследование"),
            listOf("мрт", "магнитно-резонансная томография"),
            listOf("кт", "компьютерная томография"),
            listOf("цнс", "центральная нервная система"),
            listOf("пнс", "периферическая нервная система"),
            listOf("жкт", "желудочно-кишечный тракт", "желудочно кишечный тракт"),
            listOf("ссс", "сердечно-сосудистая система", "сердечно сосудистая система"),
            listOf("оак", "общий анализ крови"),
            listOf("оам", "общий анализ мочи"),
            listOf("соэ", "скорость оседания эритроцитов"),
            listOf("днк", "дезоксирибонуклеиновая кислота"),
            listOf("рнк", "рибонуклеиновая кислота"),
            listOf("атф", "аденозинтрифосфат", "аденозинтрифосфорная кислота"),
            listOf("ибс", "ишемическая болезнь сердца"),
            listOf("хсн", "хроническая сердечная недостаточность"),
            listOf("гб", "гипертоническая болезнь"),
            listOf("сд", "сахарный диабет"),
            listOf("им", "инфаркт миокарда"),
            listOf("онмк", "острое нарушение мозгового кровообращения"),
            listOf("ивл", "искусственная вентиляция легких"),
            listOf("хобл", "хроническая обструктивная болезнь легких"),
            listOf("гэрб", "гастроэзофагеальная рефлюксная болезнь"),
            listOf("орви", "острая респираторная вирусная инфекция"),
            listOf("вич", "вирус иммунодефицита человека"),
            listOf("в/в", "внутривенно"),
            listOf("в/м", "внутримышечно"),
            listOf("п/к", "подкожно")
        )
    }
}
