package ru.susmu.test.core.storage.importer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.model.AnswerOption
import ru.susmu.test.core.model.MatchingPair
import ru.susmu.test.core.model.NumberRange
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.model.TestDocument
import java.io.File
import java.io.InputStream
import java.io.StringReader
import java.util.Base64
import java.util.UUID
import kotlin.math.abs

/**
 * Импортёр тестов формата Moodle XML (включая экспорт из MyTestXPro и картинки в Base64)
 * на базе встроенного [XmlPullParser].
 */
class MoodleXmlImporter(
    private val validator: QuestionValidator = QuestionValidator()
) : TestFormatImporter {

    override fun supports(extension: String): Boolean =
        extension.equals("xml", ignoreCase = true)

    override suspend fun import(
        inputStream: InputStream,
        fileName: String,
        mediaDir: File
    ): ImportReport = withContext(Dispatchers.IO) {
        val bytes = inputStream.readBytes()
        val (xmlText, _) = EncodingDetector.decodeText(bytes)

        val parser = XmlPullParserProvider.newParser(namespaceAware = false)
        parser.setInput(StringReader(xmlText))

        var subject = "Без предмета"
        val questions = mutableListOf<Question>()
        val warnings = mutableListOf<String>()

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG && parser.name == "question") {
                val qTypeAttr = parser.getAttributeValue(null, "type")?.lowercase().orEmpty()
                when (qTypeAttr) {
                    "category" -> {
                        val cat = parseCategoryTag(parser)
                        if (cat.isNotBlank()) subject = cat
                    }
                    "multichoice", "truefalse", "shortanswer", "numerical", "matching" -> {
                        parseQuestionTag(parser, qTypeAttr, mediaDir, warnings)?.let { questions += it }
                    }
                    else -> {
                        skipCurrentElement(parser)
                        if (qTypeAttr.isNotBlank() && qTypeAttr != "description") {
                            warnings += "Пропущен неподдерживаемый тип вопроса Moodle XML: $qTypeAttr"
                        }
                    }
                }
            }
            eventType = parser.next()
        }

        val testDoc = TestDocument(
            id = "test_${UUID.randomUUID().toString().take(8)}",
            title = fileName.stripExtension(),
            subject = subject,
            questions = questions
        )
        buildImportReport(testDoc, validator, warnings)
    }

    private fun parseCategoryTag(parser: XmlPullParser): String {
        var result = ""
        val startDepth = parser.depth
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_TAG && parser.depth == startDepth) break
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.START_TAG && parser.name == "text") {
                val raw = parser.nextText()
                result = raw.substringAfterLast('/').trim()
            }
        }
        return result
    }

    private fun parseQuestionTag(
        parser: XmlPullParser,
        moodleType: String,
        mediaDir: File,
        warnings: MutableList<String>
    ): Question? {
        val startDepth = parser.depth
        var questionName = ""
        var questionHtml = ""
        var mediaFileName: String? = null
        var singleChoiceFlag: Boolean? = null
        var defaultGrade = 1
        var generalFeedback = ""

        data class RawAnswer(
            val fraction: Double,
            val text: String,
            val tolerance: Double?
        )

        val rawAnswers = mutableListOf<RawAnswer>()
        val rawSubquestions = mutableListOf<Pair<String, String>>()

        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_TAG && parser.depth == startDepth) break
            if (event == XmlPullParser.END_DOCUMENT) break

            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "name" -> questionName = readNestedText(parser)
                    "questiontext" -> {
                        val (html, extractedMedia) = readQuestionTextBlock(parser, mediaDir, warnings)
                        questionHtml = html
                        if (extractedMedia != null) {
                            mediaFileName = extractedMedia
                        }
                    }
                    "generalfeedback" -> generalFeedback = stripHtml(readNestedText(parser))
                    "defaultgrade" -> {
                        defaultGrade = parser.nextText().trim().toDoubleOrNull()?.toInt()?.coerceAtLeast(1) ?: 1
                    }
                    "single" -> {
                        val v = parser.nextText().trim()
                        singleChoiceFlag = v.equals("true", ignoreCase = true) || v == "1"
                    }
                    "answer" -> {
                        val fraction = parser.getAttributeValue(null, "fraction")?.toDoubleOrNull() ?: 0.0
                        val (ansText, tol) = readAnswerBlock(parser)
                        rawAnswers += RawAnswer(fraction = fraction, text = ansText, tolerance = tol)
                    }
                    "subquestion" -> {
                        val pair = readSubquestionBlock(parser)
                        if (pair != null) rawSubquestions += pair
                    }
                }
            }
        }

        // Также поддерживаем Base64 <img src="data:image/...;base64,..."> из MyTestXPro
        if (mediaFileName == null) {
            mediaFileName = extractDataUriImage(questionHtml, mediaDir, warnings)
        }
        val cleanText = stripHtml(questionHtml).ifBlank { stripHtml(questionName) }
        val qId = "q_${UUID.randomUUID().toString().take(8)}"

        return when (moodleType) {
            "multichoice", "truefalse" -> {
                val options = rawAnswers.mapIndexed { idx, ans ->
                    AnswerOption(
                        id = "opt_${idx + 1}",
                        text = stripHtml(ans.text),
                        isCorrect = ans.fraction > 0.0
                    )
                }
                val isMultiple = (singleChoiceFlag == false) || options.count { it.isCorrect } > 1
                Question(
                    id = qId,
                    type = if (isMultiple) QuestionType.MULTIPLE_CHOICE else QuestionType.SINGLE_CHOICE,
                    text = cleanText,
                    mediaFileName = mediaFileName,
                    points = defaultGrade,
                    options = options,
                    explanation = generalFeedback.takeIf { it.isNotBlank() }
                )
            }

            "shortanswer" -> {
                val correctTexts = rawAnswers
                    .filter { it.fraction > 0.0 }
                    .map { stripHtml(it.text) }
                    .filter { it.isNotBlank() }
                Question(
                    id = qId,
                    type = QuestionType.TEXT_INPUT,
                    text = cleanText,
                    mediaFileName = mediaFileName,
                    points = defaultGrade,
                    correctTextAnswers = correctTexts,
                    explanation = generalFeedback.takeIf { it.isNotBlank() }
                )
            }

            "numerical" -> {
                val best = rawAnswers.firstOrNull { it.fraction > 0.0 } ?: rawAnswers.firstOrNull()
                val value = best?.text?.trim()?.replace(',', '.')?.toDoubleOrNull()
                val tol = best?.tolerance?.let { abs(it) } ?: 0.0
                val range = if (value != null) {
                    NumberRange.between(value - tol, value + tol)
                } else {
                    null
                }
                Question(
                    id = qId,
                    type = QuestionType.NUMBER_INPUT,
                    text = cleanText,
                    mediaFileName = mediaFileName,
                    points = defaultGrade,
                    numberRange = range,
                    explanation = generalFeedback.takeIf { it.isNotBlank() }
                )
            }

            "matching" -> {
                val pairs = rawSubquestions.mapIndexed { idx, (left, right) ->
                    MatchingPair(id = "pair_${idx + 1}", left = left, right = right)
                }
                Question(
                    id = qId,
                    type = QuestionType.MATCHING,
                    text = cleanText,
                    mediaFileName = mediaFileName,
                    points = defaultGrade,
                    matchingPairs = pairs,
                    explanation = generalFeedback.takeIf { it.isNotBlank() }
                )
            }

            else -> null
        }
    }

    private fun readNestedText(parser: XmlPullParser): String {
        val startDepth = parser.depth
        var text = ""
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_TAG && parser.depth == startDepth) break
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.START_TAG && parser.name == "text") {
                text = parser.nextText()
            }
        }
        return text
    }

    private fun readQuestionTextBlock(
        parser: XmlPullParser,
        mediaDir: File,
        warnings: MutableList<String>
    ): Pair<String, String?> {
        val startDepth = parser.depth
        var text = ""
        var savedMediaName: String? = null

        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_TAG && parser.depth == startDepth) break
            if (event == XmlPullParser.END_DOCUMENT) break

            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "text" -> text = parser.nextText()
                    "file" -> {
                        val fileNameAttr = parser.getAttributeValue(null, "name") ?: "image.png"
                        val encodingAttr = parser.getAttributeValue(null, "encoding") ?: "base64"
                        val rawPayload = parser.nextText().trim()
                        if (encodingAttr.equals("base64", ignoreCase = true) && rawPayload.isNotEmpty()) {
                            runCatching {
                                val decoded = Base64.getMimeDecoder().decode(rawPayload)
                                savedMediaName = ImportMediaHelper.saveMediaBytes(mediaDir, fileNameAttr, decoded)
                            }.onFailure {
                                warnings += "Не удалось декодировать медиафайл «$fileNameAttr» из Moodle XML."
                            }
                        }
                    }
                }
            }
        }
        return text to savedMediaName
    }

    private fun readAnswerBlock(parser: XmlPullParser): Pair<String, Double?> {
        val startDepth = parser.depth
        var text = ""
        var tolerance: Double? = null
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_TAG && parser.depth == startDepth) break
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "text" -> text = parser.nextText()
                    "tolerance" -> tolerance = parser.nextText().trim().replace(',', '.').toDoubleOrNull()
                }
            }
        }
        return text to tolerance
    }

    private fun readSubquestionBlock(parser: XmlPullParser): Pair<String, String>? {
        val startDepth = parser.depth
        var left = ""
        var right = ""
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_TAG && parser.depth == startDepth) break
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "text" -> left = stripHtml(parser.nextText())
                    "answer" -> right = stripHtml(readNestedText(parser))
                }
            }
        }
        return if (left.isNotBlank() && right.isNotBlank()) left to right else null
    }

    private fun skipCurrentElement(parser: XmlPullParser) {
        val startDepth = parser.depth
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_TAG && parser.depth == startDepth) break
            if (event == XmlPullParser.END_DOCUMENT) break
        }
    }

    private fun extractDataUriImage(
        html: String,
        mediaDir: File,
        warnings: MutableList<String>
    ): String? {
        val match = DATA_URI_IMG_REGEX.find(html) ?: return null
        val ext = match.groupValues[1].lowercase().let { if (it == "jpeg") "jpg" else it }
        val base64 = match.groupValues[2]
        return runCatching {
            val bytes = Base64.getMimeDecoder().decode(base64)
            ImportMediaHelper.saveMediaBytes(mediaDir, "moodle_${UUID.randomUUID().toString().take(6)}.$ext", bytes)
        }.onFailure {
            warnings += "Не удалось извлечь встроенное Base64-изображение из текста вопроса."
        }.getOrNull()
    }

    private fun stripHtml(raw: String): String {
        return raw
            .replace(DATA_URI_IMG_REGEX, " ")
            .replace(BR_P_TAG_REGEX, "\n")
            .replace(HTML_TAG_REGEX, "")
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    private companion object {
        val DATA_URI_IMG_REGEX = Regex(
            """data:image/(png|jpe?g|gif|webp);base64,([A-Za-z0-9+/=\s]+)""",
            RegexOption.IGNORE_CASE
        )
        val BR_P_TAG_REGEX = Regex("""<\s*(?:br|/p|/div)\b[^>]*>""", RegexOption.IGNORE_CASE)
        val HTML_TAG_REGEX = Regex("""<[^>]+>""")
        val MULTI_SPACE_REGEX = Regex("""\s+""")
    }
}
