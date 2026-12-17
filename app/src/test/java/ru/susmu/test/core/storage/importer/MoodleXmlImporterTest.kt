package ru.susmu.test.core.storage.importer

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.storage.exporter.MoodleXmlExporter
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Base64

class MoodleXmlImporterTest {

    @Test
    fun `parses Moodle XML with multichoice, shortanswer, numerical, matching, and Base64 media`(
        @TempDir tempDir: File
    ) = runTest {
        val samplePng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)
        val b64 = Base64.getEncoder().encodeToString(samplePng)

        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <quiz>
              <question type="category">
                <category><text>${'$'}course${'$'}/top/Патологическая физиология</text></category>
              </question>
              <question type="multichoice">
                <name><text>Q1</text></name>
                <questiontext format="html">
                  <text><![CDATA[<p>Выберите <b>симптомы</b> воспаления:</p><img src="data:image/png;base64,$b64"/>]]></text>
                </questiontext>
                <defaultgrade>2.0</defaultgrade>
                <single>false</single>
                <answer fraction="50"><text>Гиперемия</text></answer>
                <answer fraction="50"><text>Отёк</text></answer>
                <answer fraction="0"><text>Бледность</text></answer>
              </question>
              <question type="shortanswer">
                <name><text>Q2</text></name>
                <questiontext format="html"><text>Белок острой фазы?</text></questiontext>
                <answer fraction="100"><text>СРБ</text></answer>
              </question>
              <question type="numerical">
                <name><text>Q3</text></name>
                <questiontext format="html"><text>Нормальная температура тела</text></questiontext>
                <answer fraction="100">
                  <text>36.6</text>
                  <tolerance>0.4</tolerance>
                </answer>
              </question>
              <question type="matching">
                <name><text>Q4</text></name>
                <questiontext format="html"><text>Сопоставьте термины</text></questiontext>
                <subquestion><text>Тахикардия</text><answer><text>Учащение ЧСС</text></answer></subquestion>
                <subquestion><text>Брадикардия</text><answer><text>Урежение ЧСС</text></answer></subquestion>
              </question>
            </quiz>
        """.trimIndent()

        val mediaDir = File(tempDir, "media")
        val report = MoodleXmlImporter().import(
            inputStream = ByteArrayInputStream(xml.toByteArray(StandardCharsets.UTF_8)),
            fileName = "pathophys.xml",
            mediaDir = mediaDir
        )

        assertEquals("Патологическая физиология", report.test.subject)
        assertEquals(4, report.totalParsed)
        assertEquals(4, report.validCount)

        val q1 = report.test.questions[0]
        assertEquals(QuestionType.MULTIPLE_CHOICE, q1.type)
        assertEquals(2, q1.points)
        assertNotNull(q1.mediaFileName)
        assertTrue(File(mediaDir, q1.mediaFileName!!).isFile)

        val q2 = report.test.questions[1]
        assertEquals(QuestionType.TEXT_INPUT, q2.type)
        assertEquals(listOf("СРБ"), q2.correctTextAnswers)

        val q3 = report.test.questions[2]
        assertEquals(QuestionType.NUMBER_INPUT, q3.type)
        assertEquals(36.2, q3.numberRange?.min!!, 1e-6)
        assertEquals(37.0, q3.numberRange?.max!!, 1e-6)

        val q4 = report.test.questions[3]
        assertEquals(QuestionType.MATCHING, q4.type)
        assertEquals(2, q4.matchingPairs.size)

        // Round-trip через MoodleXmlExporter -> MoodleXmlImporter
        val exportedXml = MoodleXmlExporter().exportToString(report.test, mediaDir)
        val reimported = MoodleXmlImporter().import(
            inputStream = ByteArrayInputStream(exportedXml.toByteArray(StandardCharsets.UTF_8)),
            fileName = "reexported.xml",
            mediaDir = File(tempDir, "media_reimport")
        )
        assertEquals(4, reimported.validCount)
        assertEquals("Патологическая физиология", reimported.test.subject)
    }
}
