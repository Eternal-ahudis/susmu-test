package ru.susmu.test.core.storage.exporter

import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.model.TestDocument
import java.io.OutputStream
import java.nio.charset.StandardCharsets

/**
 * Экспортёр тестов в читаемый текстовый формат `.txt`,
 * совместимый с [ru.susmu.test.core.storage.importer.HeuristicTextTestParser] и MyTestXPro.
 */
class TxtTestExporter {

    fun export(
        test: TestDocument,
        outputStream: OutputStream
    ) {
        val text = exportToString(test)
        outputStream.bufferedWriter(StandardCharsets.UTF_8).use { writer ->
            writer.write(text)
        }
    }

    fun exportToString(test: TestDocument): String = buildString {
        test.questions.forEachIndexed { idx, question ->
            appendLine("${idx + 1}. ${question.text}")
            when (question.type) {
                QuestionType.SINGLE_CHOICE,
                QuestionType.MULTIPLE_CHOICE -> {
                    question.options.forEachIndexed { optIdx, option ->
                        val letter = RU_LETTERS.getOrElse(optIdx) { 'a' + optIdx }
                        val prefix = if (option.isCorrect) "+" else "-"
                        appendLine("$prefix $letter) ${option.text}")
                    }
                }

                QuestionType.TEXT_INPUT -> {
                    if (question.correctTextAnswers.isNotEmpty()) {
                        appendLine("Ответ: ${question.correctTextAnswers.joinToString("; ")}")
                    }
                }

                QuestionType.NUMBER_INPUT -> {
                    val range = question.numberRange
                    if (range != null) {
                        val answerStr = when {
                            range.min != null && range.max != null && range.min == range.max -> "${range.min}"
                            else -> "${range.min ?: ""}..${range.max ?: ""}"
                        }
                        appendLine("Ответ: $answerStr")
                    }
                }

                QuestionType.ORDERING -> {
                    question.options.forEachIndexed { pos, opt ->
                        appendLine("${pos + 1}) ${opt.text}")
                    }
                }

                QuestionType.MATCHING -> {
                    question.matchingPairs.forEach { pair ->
                        appendLine("- ${pair.left} -> ${pair.right}")
                    }
                }
            }
            appendLine()
        }
    }

    private companion object {
        const val RU_LETTERS = "абвгдежзиклмнопрстуфхцчшщэюя"
    }
}
