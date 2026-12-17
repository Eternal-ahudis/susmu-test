package ru.susmu.test.core.storage.importer

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.model.AnswerOption
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.model.TestDocument
import ru.susmu.test.core.storage.MtestArchiveManager
import ru.susmu.test.core.storage.exporter.TxtTestExporter
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets

class JsonMtestUniversalImporterTest {

    @Test
    fun `JsonTestImporter supports fallback simple array JSON`(@TempDir tempDir: File) = runTest {
        val simpleJson = """
            [
              {
                "question": "Единица измерения АД?",
                "options": ["мм рт. ст.", "Па", "Дж"],
                "answer": "мм рт. ст."
              },
              {
                "question": "Битый вопрос без вариантов",
                "options": ["Один вариант"],
                "answer": 0
              }
            ]
        """.trimIndent()

        val report = JsonTestImporter().import(
            inputStream = ByteArrayInputStream(simpleJson.toByteArray(StandardCharsets.UTF_8)),
            fileName = "simple_quiz.json",
            mediaDir = tempDir
        )

        assertEquals(2, report.totalParsed)
        assertEquals(1, report.validCount)
        assertEquals(1, report.invalidCount)
        assertTrue(report.test.questions[0].options[0].isCorrect)
    }

    @Test
    fun `UniversalTestImporter detects formats by signature and TxtTestExporter round-trips`(
        @TempDir tempDir: File
    ) = runTest {
        val archiveManager = MtestArchiveManager()
        val validator = QuestionValidator()
        val universal = UniversalTestImporter(
            importers = listOf(
                MtestImporter(archiveManager, validator),
                JsonTestImporter(validator = validator),
                MoodleXmlImporter(validator),
                CsvTestImporter(validator),
                DocxTestImporter(validator = validator),
                PdfTestImporter(validator = validator),
                TxtTestImporter(validator = validator)
            ),
            validator = validator
        )

        val testDoc = TestDocument(
            id = "t_univ",
            title = "Биохимия",
            subject = "Биохимия",
            questions = listOf(
                Question(
                    id = "q1",
                    type = QuestionType.SINGLE_CHOICE,
                    text = "Основной источник энергии в клетке?",
                    options = listOf(
                        AnswerOption("a", "АТФ", isCorrect = true),
                        AnswerOption("b", "Глюкоза", isCorrect = false)
                    )
                )
            )
        )

        // 1. .mtest передан с чужим расширением .bin -> сигнатура ZIP+manifest распознаётся как mtest
        val mtestBytes = ByteArrayOutputStream().also { out ->
            archiveManager.exportToMtest(testDoc, mediaDir = null, outputStream = out)
        }.toByteArray()
        val mtestReport = universal.import(
            inputStream = ByteArrayInputStream(mtestBytes),
            fileName = "mystery_archive.bin",
            mediaDir = File(tempDir, "m1")
        )
        assertEquals(1, mtestReport.validCount)
        assertEquals("Биохимия", mtestReport.test.title)

        // 2. Round-trip через TxtTestExporter -> UniversalTestImporter
        val exportedTxt = TxtTestExporter().exportToString(testDoc)
        val txtReport = universal.import(
            inputStream = ByteArrayInputStream(exportedTxt.toByteArray(StandardCharsets.UTF_8)),
            fileName = "biochem.txt",
            mediaDir = File(tempDir, "m2")
        )
        assertEquals(1, txtReport.validCount)
        assertTrue(txtReport.test.questions[0].options[0].isCorrect)
    }
}
