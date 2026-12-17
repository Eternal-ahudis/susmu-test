package ru.susmu.test.core.storage.importer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.model.TestDocument
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.StringReader
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * Лёгкий оффлайн-импортёр `.docx` на базе `ZipInputStream` + `XmlPullParser` (без Apache POI).
 * Читает `word/document.xml`, извлекает изображения из `word/media/` и определяет выделение
 * (жирный шрифт `<w:b/>`, подчёркивание `<w:u/>`, выделение цветом `<w:color/>`/`<w:highlight/>`)
 * у вариантов ответа как кандидатов в правильные ответы.
 */
class DocxTestImporter(
    private val heuristicParser: HeuristicTextTestParser = HeuristicTextTestParser(),
    private val validator: QuestionValidator = QuestionValidator()
) : TestFormatImporter {

    override fun supports(extension: String): Boolean =
        extension.equals("docx", ignoreCase = true)

    override suspend fun import(
        inputStream: InputStream,
        fileName: String,
        mediaDir: File
    ): ImportReport = withContext(Dispatchers.IO) {
        val bytes = inputStream.readBytes()
        var documentXml: String? = null
        var relsXml: String? = null
        val savedMediaByZipPath = mutableMapOf<String, String>()
        val warnings = mutableListOf<String>()

        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val entryName = entry.name
                validateZipPath(entryName)

                if (!entry.isDirectory) {
                    when {
                        entryName == "word/document.xml" -> {
                            documentXml = zip.readBytes().toString(StandardCharsets.UTF_8)
                        }
                        entryName == "word/_rels/document.xml.rels" -> {
                            relsXml = zip.readBytes().toString(StandardCharsets.UTF_8)
                        }
                        entryName.startsWith("word/media/") -> {
                            val rawName = entryName.removePrefix("word/media/")
                            if (rawName.isNotEmpty()) {
                                val savedName = ImportMediaHelper.saveMediaBytes(
                                    mediaDir = mediaDir,
                                    suggestedName = rawName,
                                    bytes = zip.readBytes()
                                )
                                savedMediaByZipPath["media/$rawName"] = savedName
                                savedMediaByZipPath["word/media/$rawName"] = savedName
                            }
                        }
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        val docXml = documentXml
            ?: throw IllegalArgumentException("Файл .docx не содержит word/document.xml")

        val relIdToMediaName = parseRelationships(relsXml, savedMediaByZipPath)
        val styledLines = parseDocumentParagraphs(docXml, relIdToMediaName)
        val parsed = heuristicParser.parseStyledLines(
            lines = styledLines,
            sourceFileName = fileName
        )
        warnings += parsed.warnings

        val testDoc = TestDocument(
            id = "test_${UUID.randomUUID().toString().take(8)}",
            title = fileName.stripExtension(),
            subject = "Без предмета",
            questions = parsed.questions
        )
        buildImportReport(testDoc, validator, warnings)
    }

    private fun parseRelationships(
        relsXml: String?,
        savedMediaByZipPath: Map<String, String>
    ): Map<String, String> {
        if (relsXml.isNullOrBlank()) return emptyMap()
        val result = mutableMapOf<String, String>()
        val parser = XmlPullParserProvider.newParser(namespaceAware = false)
        parser.setInput(StringReader(relsXml))

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name.substringAfterLast(':') == "Relationship") {
                val id = parser.getAttributeValue(null, "Id")
                val target = parser.getAttributeValue(null, "Target")?.trimStart('/')
                if (id != null && target != null) {
                    val saved = savedMediaByZipPath[target] ?: savedMediaByZipPath["word/$target"]
                    if (saved != null) {
                        result[id] = saved
                    }
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun parseDocumentParagraphs(
        documentXml: String,
        relIdToMediaName: Map<String, String>
    ): List<StyledLine> {
        val parser = XmlPullParserProvider.newParser(namespaceAware = false)
        parser.setInput(StringReader(documentXml))

        val lines = mutableListOf<StyledLine>()
        var inParagraph = false
        var inRun = false
        var inRunProps = false

        val paragraphText = StringBuilder()
        var currentRunText = StringBuilder()
        var currentRunHighlighted = false
        var nonEmptyRunCount = 0
        var highlightedRunCount = 0
        var paragraphMedia: String? = null

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tagName = parser.name?.substringAfterLast(':').orEmpty()
            when (event) {
                XmlPullParser.START_TAG -> when (tagName) {
                    "p" -> {
                        inParagraph = true
                        paragraphText.clear()
                        nonEmptyRunCount = 0
                        highlightedRunCount = 0
                        paragraphMedia = null
                    }
                    "r" -> if (inParagraph) {
                        inRun = true
                        currentRunText.clear()
                        currentRunHighlighted = false
                    }
                    "rPr" -> if (inRun) {
                        inRunProps = true
                    }
                    "b" -> if (inRunProps) {
                        val v = findAttr(parser, "val")
                        if (!v.equals("0", ignoreCase = true) && !v.equals("false", ignoreCase = true)) {
                            currentRunHighlighted = true
                        }
                    }
                    "u" -> if (inRunProps) {
                        val v = findAttr(parser, "val")
                        if (!v.equals("none", ignoreCase = true) && !v.equals("0", ignoreCase = true)) {
                            currentRunHighlighted = true
                        }
                    }
                    "highlight" -> if (inRunProps) {
                        val v = findAttr(parser, "val")
                        if (!v.equals("none", ignoreCase = true)) {
                            currentRunHighlighted = true
                        }
                    }
                    "color" -> if (inRunProps) {
                        val v = findAttr(parser, "val")?.lowercase()
                        if (v != null && v !in NEUTRAL_COLORS) {
                            currentRunHighlighted = true
                        }
                    }
                    "t" -> if (inRun) {
                        currentRunText.append(parser.nextText())
                    }
                    "tab" -> if (inRun) {
                        currentRunText.append(' ')
                    }
                    "br" -> if (inRun) {
                        currentRunText.append('\n')
                    }
                    "blip" -> if (inParagraph) {
                        val embedId = findAttr(parser, "embed")
                        if (embedId != null) {
                            paragraphMedia = relIdToMediaName[embedId] ?: paragraphMedia
                        }
                    }
                }

                XmlPullParser.END_TAG -> when (tagName) {
                    "rPr" -> inRunProps = false
                    "r" -> if (inRun) {
                        val runStr = currentRunText.toString()
                        if (runStr.isNotBlank()) {
                            nonEmptyRunCount++
                            if (currentRunHighlighted) {
                                highlightedRunCount++
                            }
                        }
                        paragraphText.append(runStr)
                        inRun = false
                        inRunProps = false
                    }
                    "p" -> if (inParagraph) {
                        val isParagraphHighlighted = nonEmptyRunCount > 0 && highlightedRunCount == nonEmptyRunCount
                        val rawParagraph = paragraphText.toString()
                        val subLines = rawParagraph.split('\n')
                        subLines.forEachIndexed { idx, sub ->
                            if (sub.isNotBlank() || (idx == 0 && paragraphMedia != null)) {
                                lines += StyledLine(
                                    text = sub,
                                    isHighlighted = isParagraphHighlighted,
                                    mediaFileName = if (idx == 0) paragraphMedia else null
                                )
                            }
                        }
                        inParagraph = false
                    }
                }
            }
            event = parser.next()
        }
        return lines
    }

    private fun findAttr(parser: XmlPullParser, localName: String): String? {
        for (i in 0 until parser.attributeCount) {
            val attrName = parser.getAttributeName(i)
            if (attrName == localName || attrName.endsWith(":$localName")) {
                return parser.getAttributeValue(i)
            }
        }
        return null
    }

    private fun validateZipPath(entryName: String) {
        if (entryName.startsWith("/") ||
            entryName.startsWith("\\") ||
            entryName.contains('\\') ||
            entryName.contains(':') ||
            entryName.split('/').any { it == ".." }
        ) {
            throw SecurityException("Обнаружена попытка Zip Slip в .docx: $entryName")
        }
    }

    private companion object {
        val NEUTRAL_COLORS = setOf("auto", "000000", "1d1d1b", "000001")
    }
}
