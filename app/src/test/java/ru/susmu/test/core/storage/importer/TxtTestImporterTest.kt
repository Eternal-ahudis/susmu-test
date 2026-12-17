package ru.susmu.test.core.storage.importer

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionType
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.Charset

class TxtTestImporterTest {

    @Test
    fun `imports Windows-1251 txt with markers, answer lines, and pinToBottom`(
        @TempDir tempDir: File
    ) = runTest {
        val raw = """
            1. Какой сосуд выходит из левого желудочка?
            + а) Аорта
            - б) Лёгочный ствол
            - в) Верхняя полая вена
            - г) Все вышеперечисленные

            Вопрос 2: Выберите форменные элементы крови:
            * а) Эритроциты
            б) Миоциты
            * в) Тромбоциты

            3. Крупнейшая железа организма человека?
            Ответ: Печень
        """.trimIndent()

        val cp1251Bytes = raw.toByteArray(Charset.forName("windows-1251"))
        val importer = TxtTestImporter()

        val report = importer.import(
            inputStream = ByteArrayInputStream(cp1251Bytes),
            fileName = "anatomy_cp1251.txt",
            mediaDir = tempDir
        )

        assertEquals(3, report.totalParsed)
        assertEquals(3, report.validCount)
        assertEquals(0, report.invalidCount)

        val q1 = report.test.questions[0]
        assertEquals(QuestionType.SINGLE_CHOICE, q1.type)
        assertTrue(q1.options[0].isCorrect)
        assertFalse(q1.options[1].isCorrect)
        assertTrue(q1.options[3].pinToBottom)

        val q2 = report.test.questions[1]
        assertEquals(QuestionType.MULTIPLE_CHOICE, q2.type)
        assertTrue(q2.options[0].isCorrect)
        assertFalse(q2.options[1].isCorrect)
        assertTrue(q2.options[2].isCorrect)

        val q3 = report.test.questions[2]
        assertEquals(QuestionType.TEXT_INPUT, q3.type)
        assertEquals(listOf("Печень"), q3.correctTextAnswers)
    }

    @Test
    fun `applies end-of-document answer keys block`(
        @TempDir tempDir: File
    ) = runTest {
        val raw = """
            1. Нормальная температура тела?
            а) 36.6 °C
            б) 39.5 °C

            2. Какие органы участвуют в газообмене?
            а) Сердце
            б) Лёгкие
            в) Бронхи

            Ключи: 1-а, 2-б,в
        """.trimIndent()

        val report = TxtTestImporter().import(
            inputStream = ByteArrayInputStream(raw.toByteArray(Charsets.UTF_8)),
            fileName = "keys_block.txt",
            mediaDir = tempDir
        )

        assertEquals(2, report.validCount)
        assertTrue(report.test.questions[0].options[0].isCorrect)
        assertEquals(QuestionType.MULTIPLE_CHOICE, report.test.questions[1].type)
        assertTrue(report.test.questions[1].options[1].isCorrect)
        assertTrue(report.test.questions[1].options[2].isCorrect)
    }

    @Test
    fun `delegates to AiFallbackTestParser when heuristic parser finds no questions`(
        @TempDir tempDir: File
    ) = runTest {
        val aiFallback = object : AiFallbackTestParser {
            override val isAvailable: Boolean = true
            override suspend fun parseUnstructuredText(
                rawText: String,
                sourceFileName: String
            ): List<Question> = listOf(
                Question(
                    id = "ai_1",
                    type = QuestionType.TEXT_INPUT,
                    text = "ИИ-распознанный вопрос",
                    correctTextAnswers = listOf("Ответ")
                )
            )
        }
        val importer = TxtTestImporter(HeuristicTextTestParser(aiFallback))

        val report = importer.import(
            inputStream = ByteArrayInputStream("Неструктурированный конспект лекции".toByteArray()),
            fileName = "notes.txt",
            mediaDir = tempDir
        )

        assertEquals(1, report.validCount)
        assertEquals("ai_1", report.test.questions.first().id)
        assertTrue(report.warnings.any { it.contains("ИИ-разбор") })
    }
}
