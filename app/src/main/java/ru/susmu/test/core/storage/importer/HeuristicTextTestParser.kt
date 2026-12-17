package ru.susmu.test.core.storage.importer

import ru.susmu.test.core.model.AnswerOption
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionType
import java.util.UUID

/**
 * Строка документа для эвристического парсера с опциональным флагом выделения из `.docx`
 * (жирный шрифт, подчёркивание, цвет) и привязанным именем медиафайла.
 */
data class StyledLine(
    val text: String,
    val isHighlighted: Boolean = false,
    val mediaFileName: String? = null
)

/**
 * Эвристический парсер типовой вузовской текстовой разметки для `.txt`, `.docx` и `.pdf`.
 * Поддерживает нумерацию вопросов (`1.`, `1)`, `Вопрос 1:`), варианты (`а)`, `б)`, `a)`, `A.`, `-`, `+`, `*`),
 * маркеры правильных ответов (`+`, `*`, `!`, `Ответ: ...`, блок `Ключи: 1-а, 2-в...`)
 * и признак выделения шрифтом из `.docx`.
 */
class HeuristicTextTestParser(
    private val aiFallbackParser: AiFallbackTestParser = NoOpAiFallbackTestParser()
) {

    data class ParseOutput(
        val questions: List<Question>,
        val warnings: List<String> = emptyList()
    )

    private data class DraftOption(
        val label: String?,
        val text: String,
        var isCorrect: Boolean
    )

    private data class DraftQuestion(
        val number: Int?,
        val textBuilder: StringBuilder,
        var mediaFileName: String? = null,
        val options: MutableList<DraftOption> = mutableListOf(),
        val inlineAnswers: MutableList<String> = mutableListOf()
    )

    suspend fun parsePlainText(
        rawText: String,
        sourceFileName: String = "test.txt"
    ): ParseOutput {
        val lines = rawText
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')
            .map { StyledLine(text = it) }
        return parseStyledLines(lines, rawText, sourceFileName)
    }

    suspend fun parseStyledLines(
        lines: List<StyledLine>,
        rawFallbackText: String = lines.joinToString("\n") { it.text },
        sourceFileName: String = "document"
    ): ParseOutput {
        val warnings = mutableListOf<String>()
        val drafts = mutableListOf<DraftQuestion>()
        val answerKeyBlock = mutableMapOf<Int, List<String>>()

        var current: DraftQuestion? = null
        var inKeysBlock = false
        var autoNumberCounter = 1

        for (rawLine in lines) {
            val trimmed = rawLine.text.trim()
            if (trimmed.isEmpty()) {
                if (rawLine.mediaFileName != null && current != null && current.mediaFileName == null) {
                    current.mediaFileName = rawLine.mediaFileName
                }
                continue
            }

            // Блок ключей в конце документа: "Ключи: 1-а, 2-б,в..." или "Ответы:"
            val keysHeaderMatch = KEYS_BLOCK_HEADER_REGEX.matchEntire(trimmed)
            if (keysHeaderMatch != null) {
                inKeysBlock = true
                parseKeyEntries(keysHeaderMatch.groupValues[1], answerKeyBlock)
                continue
            }
            if (inKeysBlock) {
                if (QUESTION_HEADER_REGEX.matches(trimmed)) {
                    inKeysBlock = false
                } else {
                    parseKeyEntries(trimmed, answerKeyBlock)
                    continue
                }
            }

            // Строка "Ответ: а" / "Правильный ответ: а, б" / "Ответ: аорта"
            val answerLineMatch = ANSWER_LINE_REGEX.matchEntire(trimmed)
            if (answerLineMatch != null && current != null) {
                val rawAnswer = answerLineMatch.groupValues[1].trim()
                if (rawAnswer.isNotEmpty()) {
                    current.inlineAnswers += rawAnswer
                }
                continue
            }

            // Вариант ответа (проверяем ДО вопроса, чтобы не спутать "1)" внутри вопроса или "+" / "-")
            val optionMatch = parseOptionLine(trimmed, rawLine.isHighlighted)
            if (optionMatch != null && current != null) {
                current.options += optionMatch
                if (rawLine.mediaFileName != null && current.mediaFileName == null) {
                    current.mediaFileName = rawLine.mediaFileName
                }
                continue
            }

            // Заголовок нового вопроса
            val questionMatch = QUESTION_HEADER_REGEX.matchEntire(trimmed)
            if (questionMatch != null) {
                val parsedNum = questionMatch.groupValues[1].toIntOrNull()
                    ?: questionMatch.groupValues[2].toIntOrNull()
                    ?: autoNumberCounter
                autoNumberCounter = parsedNum + 1
                val qText = questionMatch.groupValues[3].trim()
                val draft = DraftQuestion(
                    number = parsedNum,
                    textBuilder = StringBuilder(qText),
                    mediaFileName = rawLine.mediaFileName
                )
                drafts += draft
                current = draft
                continue
            }

            // Многострочное продолжение текста вопроса или последнего варианта
            if (current != null) {
                if (current.options.isEmpty()) {
                    if (current.textBuilder.isNotEmpty()) {
                        current.textBuilder.append(' ')
                    }
                    current.textBuilder.append(trimmed)
                    if (rawLine.mediaFileName != null && current.mediaFileName == null) {
                        current.mediaFileName = rawLine.mediaFileName
                    }
                } else {
                    val lastIdx = current.options.lastIndex
                    val lastOpt = current.options[lastIdx]
                    current.options[lastIdx] = lastOpt.copy(
                        text = "${lastOpt.text} $trimmed".trim()
                    )
                }
            }
        }

        // Преобразуем черновики в доменные Question
        val questions = drafts.mapIndexed { idx, draft ->
            val questionNum = draft.number ?: (idx + 1)
            val blockKeys = answerKeyBlock[questionNum].orEmpty()
            buildQuestion(draft, blockKeys)
        }

        if (questions.isEmpty() && aiFallbackParser.isAvailable) {
            warnings += "Эвристический парсер не распознал разметку, применён ИИ-разбор."
            val aiQuestions = aiFallbackParser.parseUnstructuredText(rawFallbackText, sourceFileName)
            return ParseOutput(questions = aiQuestions, warnings = warnings)
        }

        if (questions.isEmpty()) {
            warnings += "Не удалось распознать ни одного вопроса в файле «$sourceFileName»."
        }

        return ParseOutput(questions = questions, warnings = warnings)
    }

    private fun parseOptionLine(trimmed: String, isHighlighted: Boolean): DraftOption? {
        // Формат: "+ а) Вариант", "* a. Вариант", "! Вариант", "+ Вариант", "- Вариант"
        val markerFirst = LEADING_MARKER_OPTION_REGEX.matchEntire(trimmed)
        if (markerFirst != null) {
            val marker = markerFirst.groupValues[1]
            val label = markerFirst.groupValues[2].takeIf { it.isNotBlank() }
            val body = markerFirst.groupValues[3].trim()
            if (body.isNotEmpty()) {
                val (cleanBody, trailingCorrect) = stripTrailingCorrectMarker(body)
                return DraftOption(
                    label = label?.lowercase(),
                    text = cleanBody,
                    isCorrect = marker in POSITIVE_MARKERS || trailingCorrect || isHighlighted
                )
            }
        }

        // Формат: "а) Вариант", "б. Вариант", "A) Вариант", "b) Вариант"
        val lettered = LETTERED_OPTION_REGEX.matchEntire(trimmed)
        if (lettered != null) {
            val label = lettered.groupValues[1].lowercase()
            val body = lettered.groupValues[2].trim()
            if (body.isNotEmpty()) {
                val (cleanBody, trailingCorrect) = stripTrailingCorrectMarker(body)
                return DraftOption(
                    label = label,
                    text = cleanBody,
                    isCorrect = trailingCorrect || isHighlighted
                )
            }
        }

        return null
    }

    private fun stripTrailingCorrectMarker(body: String): Pair<String, Boolean> {
        val trimmed = body.trim()
        val trailing = TRAILING_MARKER_REGEX.find(trimmed)
        return if (trailing != null) {
            trimmed.removeRange(trailing.range).trim() to true
        } else {
            trimmed to false
        }
    }

    private fun parseKeyEntries(line: String, target: MutableMap<Int, List<String>>) {
        for (match in KEY_PAIR_REGEX.findAll(line)) {
            val qNum = match.groupValues[1].toIntOrNull() ?: continue
            val rawTokens = match.groupValues[2]
                .split(',', ' ')
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
            if (rawTokens.isNotEmpty()) {
                target[qNum] = (target[qNum].orEmpty() + rawTokens).distinct()
            }
        }
    }

    private fun buildQuestion(
        draft: DraftQuestion,
        blockKeys: List<String>
    ): Question {
        val options = draft.options.map { it.copy() }.toMutableList()
        val allKeyTokens = (draft.inlineAnswers.flatMap { splitAnswerTokens(it) } + blockKeys)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (options.isNotEmpty() && allKeyTokens.isNotEmpty()) {
            applyAnswerKeysToOptions(options, allKeyTokens)
        }

        val qText = draft.textBuilder.toString().trim()
        val qId = "q_${UUID.randomUUID().toString().take(8)}"

        return if (options.isEmpty()) {
            val textAnswers = draft.inlineAnswers
                .flatMap { it.split(';', '|') }
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .ifEmpty { blockKeys }
                .distinct()

            Question(
                id = qId,
                type = QuestionType.TEXT_INPUT,
                text = qText,
                mediaFileName = draft.mediaFileName,
                correctTextAnswers = textAnswers
            )
        } else {
            val answerOptions = options.mapIndexed { idx, opt ->
                AnswerOption(
                    id = "opt_${idx + 1}",
                    text = opt.text,
                    isCorrect = opt.isCorrect,
                    pinToBottom = shouldPinToBottom(opt.text)
                )
            }
            val correctCount = answerOptions.count { it.isCorrect }
            val qType = if (correctCount > 1) {
                QuestionType.MULTIPLE_CHOICE
            } else {
                QuestionType.SINGLE_CHOICE
            }

            Question(
                id = qId,
                type = qType,
                text = qText,
                mediaFileName = draft.mediaFileName,
                options = answerOptions
            )
        }
    }

    private fun applyAnswerKeysToOptions(
        options: MutableList<DraftOption>,
        tokens: List<String>
    ) {
        for (token in tokens) {
            val low = token.lowercase()
            // 1. По буквенному префиксу ("а", "б", "a", "b")
            val byLabelIdx = options.indexOfFirst { it.label != null && it.label == low }
            if (byLabelIdx >= 0) {
                options[byLabelIdx].isCorrect = true
                continue
            }
            // 2. По порядковому номеру ("1", "2"...)
            val numericIdx = low.toIntOrNull()?.minus(1)
            if (numericIdx != null && numericIdx in options.indices) {
                options[numericIdx].isCorrect = true
                continue
            }
            // 3. По букве русского/латинского алфавита по индексу, если варианты были через "-"
            val alphaIdx = russianOrLatinLetterToIndex(low)
            if (alphaIdx != null && alphaIdx in options.indices) {
                options[alphaIdx].isCorrect = true
                continue
            }
            // 4. По точному тексту варианта
            val byTextIdx = options.indexOfFirst { it.text.equals(token, ignoreCase = true) }
            if (byTextIdx >= 0) {
                options[byTextIdx].isCorrect = true
            }
        }
    }

    private fun splitAnswerTokens(raw: String): List<String> {
        return raw.split(',', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    private fun russianOrLatinLetterToIndex(token: String): Int? {
        if (token.length != 1) return null
        val ch = token[0]
        val ruIdx = RU_LETTERS.indexOf(ch)
        if (ruIdx >= 0) return ruIdx
        val enIdx = EN_LETTERS.indexOf(ch)
        if (enIdx >= 0) return enIdx
        return null
    }

    private fun shouldPinToBottom(optionText: String): Boolean {
        val low = optionText.lowercase()
        return PIN_BOTTOM_KEYWORDS.any { low.contains(it) }
    }

    private companion object {
        val POSITIVE_MARKERS = setOf("+", "*", "!", "[+]", "[*]", "[x]", "[X]", "(+)")

        val QUESTION_HEADER_REGEX = Regex(
            """^(?:(?:Вопрос|Задание)\s*(?:№\s*)?(\d+)\s*[.:)]|(\d+)\s*[.)])\s*(.+)$""",
            RegexOption.IGNORE_CASE
        )

        val LEADING_MARKER_OPTION_REGEX = Regex(
            """^(\+|\*|!|-|–|—|\[\+\]|\[\*\]|\[x\]|\(\+\))\s*(?:([а-яА-Яa-zA-Z])\s*[.)]\s*)?(.+)$"""
        )

        val LETTERED_OPTION_REGEX = Regex(
            """^([а-яА-Яa-zA-Z])\s*[.)]\s+(.+)$"""
        )

        val TRAILING_MARKER_REGEX = Regex(
            """(?:\s*(?:\(\+\)|\[\+\]|\(верный\)|\(правильный\)|\(\*\)|\+|\*))$""",
            RegexOption.IGNORE_CASE
        )

        val ANSWER_LINE_REGEX = Regex(
            """^(?:Правильный\s+ответ|Верный\s+ответ|Ответ)\s*:\s*(.+)$""",
            RegexOption.IGNORE_CASE
        )

        val KEYS_BLOCK_HEADER_REGEX = Regex(
            """^(?:Ключи(?:\s+к\s+тесту)?|Таблица\s+ответов|Ответы)\s*:\s*(.*)$""",
            RegexOption.IGNORE_CASE
        )

        val KEY_PAIR_REGEX = Regex(
            """(\d+)\s*[-–:.]\s*([а-яА-Яa-zA-Z0-9]+(?:\s*,\s*[а-яА-Яa-zA-Z0-9]+(?!\s*[-–:.]))*)"""
        )

        const val RU_LETTERS = "абвгдежзиклмнопрстуфхцчшщэюя"
        const val EN_LETTERS = "abcdefghijklmnopqrstuvwxyz"

        val PIN_BOTTOM_KEYWORDS = listOf(
            "все вышеперечисленн",
            "всё вышеперечисленн",
            "все перечисленн",
            "всё перечисленн",
            "ни один из перечисленн",
            "верны все",
            "правильны все"
        )
    }
}
