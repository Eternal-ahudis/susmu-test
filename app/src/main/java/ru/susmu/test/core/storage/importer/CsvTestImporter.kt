package ru.susmu.test.core.storage.importer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.model.AnswerOption
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.model.TestDocument
import java.io.File
import java.io.InputStream
import java.util.UUID

/**
 * Импортёр табличных тестов из CSV/TSV с автоопределением разделителя (`,` / `;` / `\t`)
 * и кодировки (UTF-8 / Windows-1251).
 */
class CsvTestImporter(
    private val validator: QuestionValidator = QuestionValidator()
) : TestFormatImporter {

    override fun supports(extension: String): Boolean =
        extension.equals("csv", ignoreCase = true) || extension.equals("tsv", ignoreCase = true)

    override suspend fun import(
        inputStream: InputStream,
        fileName: String,
        mediaDir: File
    ): ImportReport = withContext(Dispatchers.IO) {
        val bytes = inputStream.readBytes()
        val (text, _) = EncodingDetector.decodeText(bytes)
        val warnings = mutableListOf<String>()

        val nonEmptyLines = text.replace("\r\n", "\n").replace('\r', '\n')
        val delimiter = detectDelimiter(nonEmptyLines, fileName)
        val rows = parseCsvRows(nonEmptyLines, delimiter).filter { row -> row.any { it.isNotBlank() } }

        if (rows.isEmpty()) {
            warnings += "CSV-файл пуст."
            return@withContext buildImportReport(
                test = TestDocument(
                    id = "test_${UUID.randomUUID().toString().take(8)}",
                    title = fileName.stripExtension(),
                    subject = "Без предмета"
                ),
                validator = validator,
                warnings = warnings
            )
        }

        val firstRow = rows.first()
        val hasHeader = looksLikeHeader(firstRow)
        val dataRows = if (hasHeader) rows.drop(1) else rows
        val colMap = if (hasHeader) resolveHeaderColumns(firstRow) else null

        val questions = dataRows.mapIndexedNotNull { idx, row ->
            parseRowToQuestion(row, idx, colMap)
        }

        val testDoc = TestDocument(
            id = "test_${UUID.randomUUID().toString().take(8)}",
            title = fileName.stripExtension(),
            subject = "Без предмета",
            questions = questions
        )
        buildImportReport(testDoc, validator, warnings)
    }

    private fun detectDelimiter(text: String, fileName: String): Char {
        if (fileName.endsWith(".tsv", ignoreCase = true)) return '\t'
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val candidates = listOf(';', ',', '\t')
        return candidates.maxByOrNull { ch -> countOutsideQuotes(firstLine, ch) } ?: ','
    }

    private fun countOutsideQuotes(line: String, target: Char): Int {
        var inQuotes = false
        var count = 0
        for (ch in line) {
            if (ch == '"') inQuotes = !inQuotes
            else if (ch == target && !inQuotes) count++
        }
        return count
    }

    private fun parseCsvRows(text: String, delimiter: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val currentCell = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < text.length) {
            val ch = text[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < text.length && text[i + 1] == '"') {
                        currentCell.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delimiter && !inQuotes -> {
                    currentRow += currentCell.toString().trim()
                    currentCell.clear()
                }
                ch == '\n' && !inQuotes -> {
                    currentRow += currentCell.toString().trim()
                    currentCell.clear()
                    rows += currentRow.toList()
                    currentRow.clear()
                }
                else -> currentCell.append(ch)
            }
            i++
        }
        if (currentCell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow += currentCell.toString().trim()
            rows += currentRow.toList()
        }
        return rows
    }

    private data class ColumnMap(
        val questionIdx: Int,
        val optionIndices: List<Int>,
        val answerIdx: Int,
        val pointsIdx: Int?
    )

    private fun looksLikeHeader(row: List<String>): Boolean {
        val joined = row.joinToString(" ").lowercase()
        return listOf("вопрос", "question", "ответ", "answer", "вариант", "option").any { joined.contains(it) }
    }

    private fun resolveHeaderColumns(header: List<String>): ColumnMap {
        val low = header.map { it.lowercase().trim() }
        val qIdx = low.indexOfFirst { it in listOf("question", "вопрос", "текст", "text") }.takeIf { it >= 0 } ?: 0
        val ansIdx = low.indexOfFirst { it in listOf("answer", "correct", "ответ", "правильный ответ", "ключ") }
            .takeIf { it >= 0 } ?: low.lastIndex
        val ptsIdx = low.indexOfFirst { it in listOf("points", "баллы", "балл", "score") }.takeIf { it >= 0 }
        val optionIndices = low.indices.filter { idx ->
            idx != qIdx && idx != ansIdx && idx != ptsIdx &&
                (low[idx].startsWith("option") ||
                    low[idx].startsWith("вариант") ||
                    low[idx].matches(Regex("[a-fа-е1-6]")) ||
                    idx in (qIdx + 1) until ansIdx)
        }
        return ColumnMap(qIdx, optionIndices, ansIdx, ptsIdx)
    }

    private fun parseRowToQuestion(
        row: List<String>,
        rowIndex: Int,
        colMap: ColumnMap?
    ): Question? {
        if (row.all { it.isBlank() }) return null

        val qIdx = colMap?.questionIdx ?: 0
        val qText = row.getOrNull(qIdx).orEmpty().trim()
        val ansIdx = colMap?.answerIdx ?: row.lastIndex
        val rawAnswer = if (ansIdx != qIdx) row.getOrNull(ansIdx).orEmpty().trim() else ""
        val optionIndices = colMap?.optionIndices ?: (1 until ansIdx).toList()

        val optionTexts = optionIndices.mapNotNull { idx ->
            row.getOrNull(idx)?.trim()?.takeIf { it.isNotEmpty() }
        }
        val points = colMap?.pointsIdx?.let { row.getOrNull(it)?.toIntOrNull() }?.coerceAtLeast(1) ?: 1
        val qId = "q_${rowIndex + 1}"

        if (optionTexts.isEmpty()) {
            val answers = rawAnswer.split('|', ';').map { it.trim() }.filter { it.isNotEmpty() }
            return Question(
                id = qId,
                type = QuestionType.TEXT_INPUT,
                text = qText,
                points = points,
                correctTextAnswers = answers
            )
        }

        val answerTokens = rawAnswer.split(',', '|').map { it.trim() }.filter { it.isNotEmpty() }
        val options = optionTexts.mapIndexed { idx, text ->
            val isCorrect = answerTokens.any { token ->
                val num = token.toIntOrNull()
                when {
                    num != null -> (num - 1) == idx
                    token.length == 1 -> letterToIndex(token[0]) == idx
                    else -> text.equals(token, ignoreCase = true)
                }
            }
            AnswerOption(id = "opt_${idx + 1}", text = text, isCorrect = isCorrect)
        }

        val qType = if (options.count { it.isCorrect } > 1) {
            QuestionType.MULTIPLE_CHOICE
        } else {
            QuestionType.SINGLE_CHOICE
        }
        return Question(
            id = qId,
            type = qType,
            text = qText,
            points = points,
            options = options
        )
    }

    private fun letterToIndex(ch: Char): Int? {
        val low = ch.lowercaseChar()
        val ru = "абвгдежз".indexOf(low)
        if (ru >= 0) return ru
        val en = "abcdefgh".indexOf(low)
        if (en >= 0) return en
        return null
    }
}
