package ru.susmu.test.core.storage.exporter

import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.model.TestDocument
import java.io.File
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.Base64
import kotlin.math.abs

/**
 * Экспортёр тестов в формат Moodle XML (совместим с вузовским Moodle и MyTestXPro).
 */
class MoodleXmlExporter {

    fun export(
        test: TestDocument,
        outputStream: OutputStream,
        mediaDir: File? = null
    ) {
        val xml = exportToString(test, mediaDir)
        outputStream.bufferedWriter(StandardCharsets.UTF_8).use { writer ->
            writer.write(xml)
        }
    }

    fun exportToString(
        test: TestDocument,
        mediaDir: File? = null
    ): String = buildString {
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine("<quiz>")

        if (test.subject.isNotBlank()) {
            appendLine("""  <question type="category">""")
            appendLine("    <category>")
            appendLine("      <text>\$course\$/top/${escapeXml(test.subject)}</text>")
            appendLine("    </category>")
            appendLine("  </question>")
        }

        test.questions.forEachIndexed { idx, question ->
            appendQuestion(this, question, idx + 1, mediaDir)
        }

        appendLine("</quiz>")
    }

    private fun appendQuestion(
        sb: StringBuilder,
        q: Question,
        index: Int,
        mediaDir: File?
    ) {
        val moodleType = when (q.type) {
            QuestionType.SINGLE_CHOICE,
            QuestionType.MULTIPLE_CHOICE -> "multichoice"
            QuestionType.TEXT_INPUT -> "shortanswer"
            QuestionType.NUMBER_INPUT -> "numerical"
            QuestionType.MATCHING,
            QuestionType.ORDERING -> "matching"
        }

        sb.appendLine("""  <question type="$moodleType">""")
        sb.appendLine("    <name><text>${escapeXml("Q$index")}</text></name>")

        val mediaFile = resolveMediaFile(q.mediaFileName, mediaDir)
        val imgHtml = if (mediaFile != null) {
            """<p><img src="@@PLUGINFILE@@/${escapeXml(mediaFile.name)}" alt="" /></p>"""
        } else {
            ""
        }

        sb.appendLine("""    <questiontext format="html">""")
        sb.appendLine("      <text><![CDATA[<p>${escapeHtml(q.text)}</p>$imgHtml]]></text>")
        if (mediaFile != null) {
            val encoded = Base64.getEncoder().encodeToString(mediaFile.readBytes())
            sb.appendLine("""      <file name="${escapeXml(mediaFile.name)}" path="/" encoding="base64">$encoded</file>""")
        }
        sb.appendLine("    </questiontext>")

        if (!q.explanation.isNullOrBlank()) {
            sb.appendLine("""    <generalfeedback format="html"><text>${escapeXml(q.explanation)}</text></generalfeedback>""")
        }
        sb.appendLine("    <defaultgrade>${q.points}.0</defaultgrade>")

        when (q.type) {
            QuestionType.SINGLE_CHOICE,
            QuestionType.MULTIPLE_CHOICE -> {
                val isSingle = q.type == QuestionType.SINGLE_CHOICE
                sb.appendLine("    <single>$isSingle</single>")
                sb.appendLine("    <shuffleanswers>true</shuffleanswers>")
                val correctCount = q.options.count { it.isCorrect }.coerceAtLeast(1)
                val correctFraction = if (isSingle) "100" else formatFraction(100.0 / correctCount)
                q.options.forEach { opt ->
                    val fraction = if (opt.isCorrect) correctFraction else "0"
                    sb.appendLine("""    <answer fraction="$fraction" format="html">""")
                    sb.appendLine("      <text>${escapeXml(opt.text)}</text>")
                    sb.appendLine("    </answer>")
                }
            }

            QuestionType.TEXT_INPUT -> {
                sb.appendLine("    <usecase>0</usecase>")
                q.correctTextAnswers.forEach { ans ->
                    sb.appendLine("""    <answer fraction="100" format="moodle_auto_format">""")
                    sb.appendLine("      <text>${escapeXml(ans)}</text>")
                    sb.appendLine("    </answer>")
                }
            }

            QuestionType.NUMBER_INPUT -> {
                val min = q.numberRange?.min ?: q.numberRange?.max ?: 0.0
                val max = q.numberRange?.max ?: q.numberRange?.min ?: 0.0
                val mid = (min + max) / 2.0
                val tol = abs(max - min) / 2.0
                sb.appendLine("""    <answer fraction="100" format="moodle_auto_format">""")
                sb.appendLine("      <text>$mid</text>")
                sb.appendLine("      <tolerance>$tol</tolerance>")
                sb.appendLine("    </answer>")
            }

            QuestionType.MATCHING -> {
                q.matchingPairs.forEach { pair ->
                    sb.appendLine("""    <subquestion format="html">""")
                    sb.appendLine("      <text>${escapeXml(pair.left)}</text>")
                    sb.appendLine("      <answer><text>${escapeXml(pair.right)}</text></answer>")
                    sb.appendLine("    </subquestion>")
                }
            }

            QuestionType.ORDERING -> {
                q.options.forEachIndexed { pos, opt ->
                    sb.appendLine("""    <subquestion format="html">""")
                    sb.appendLine("      <text>${pos + 1}</text>")
                    sb.appendLine("      <answer><text>${escapeXml(opt.text)}</text></answer>")
                    sb.appendLine("    </subquestion>")
                }
            }
        }

        sb.appendLine("  </question>")
    }

    private fun resolveMediaFile(fileName: String?, mediaDir: File?): File? {
        if (fileName.isNullOrBlank() || mediaDir == null || !mediaDir.isDirectory) return null
        if (fileName.contains("..") || fileName.contains('/') || fileName.contains('\\')) return null
        val file = File(mediaDir, fileName)
        return file.takeIf { it.isFile }
    }

    private fun formatFraction(value: Double): String {
        return if (value % 1.0 == 0.0) value.toInt().toString() else "%.5f".format(java.util.Locale.US, value)
    }

    private fun escapeXml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}
