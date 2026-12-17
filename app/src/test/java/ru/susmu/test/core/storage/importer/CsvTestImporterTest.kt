package ru.susmu.test.core.storage.importer

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.susmu.test.core.model.QuestionType
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

class CsvTestImporterTest {

    @Test
    fun `imports Windows-1251 semicolon-separated CSV`(@TempDir tempDir: File) = runTest {
        val csv = """
            Вопрос;Вариант А;Вариант Б;Вариант В;Ответ;Баллы
            "Пульс, норма в покое";60-90 уд/мин;120-140 уд/мин;20-30 уд/мин;А;2
            Выберите артерии;Аорта;Полая вена;Сонная артерия;А,В;3
        """.trimIndent()

        val bytes = csv.toByteArray(Charset.forName("windows-1251"))
        val report = CsvTestImporter().import(
            inputStream = ByteArrayInputStream(bytes),
            fileName = "physiology.csv",
            mediaDir = tempDir
        )

        assertEquals(2, report.totalParsed)
        assertEquals(2, report.validCount)

        val q1 = report.test.questions[0]
        assertEquals(QuestionType.SINGLE_CHOICE, q1.type)
        assertEquals("Пульс, норма в покое", q1.text)
        assertEquals(2, q1.points)
        assertTrue(q1.options[0].isCorrect)

        val q2 = report.test.questions[1]
        assertEquals(QuestionType.MULTIPLE_CHOICE, q2.type)
        assertEquals(3, q2.points)
        assertTrue(q2.options[0].isCorrect)
        assertTrue(q2.options[2].isCorrect)
    }

    @Test
    fun `imports UTF-8 comma-separated CSV and TSV`(@TempDir tempDir: File) = runTest {
        val commaCsv = """
            question,option1,option2,answer
            "Столица Южного Урала?",Челябинск,Тюмень,1
        """.trimIndent()

        val reportCsv = CsvTestImporter().import(
            inputStream = ByteArrayInputStream(commaCsv.toByteArray(StandardCharsets.UTF_8)),
            fileName = "geo.csv",
            mediaDir = tempDir
        )
        assertEquals(1, reportCsv.validCount)
        assertTrue(reportCsv.test.questions[0].options[0].isCorrect)

        val tsv = "question\tanswer\nГлавный орган кровообращения?\tСердце"
        val reportTsv = CsvTestImporter().import(
            inputStream = ByteArrayInputStream(tsv.toByteArray(StandardCharsets.UTF_8)),
            fileName = "simple.tsv",
            mediaDir = tempDir
        )
        assertEquals(1, reportTsv.validCount)
        assertEquals(QuestionType.TEXT_INPUT, reportTsv.test.questions[0].type)
        assertEquals(listOf("Сердце"), reportTsv.test.questions[0].correctTextAnswers)
    }
}
