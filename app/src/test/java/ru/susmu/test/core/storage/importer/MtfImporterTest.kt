package ru.susmu.test.core.storage.importer

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.storage.MtestArchiveManager
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

class MtfImporterTest {

    private class SyntheticMtfWriter {
        private val out = ByteArrayOutputStream()

        fun u8(v: Int) {
            out.write(v and 0xFF)
        }

        fun i32(v: Int) {
            out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        }

        fun f64(v: Double) {
            out.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putDouble(v).array())
        }

        fun str(s: String) {
            i32(s.length)
            if (s.isNotEmpty()) {
                out.write(s.toByteArray(StandardCharsets.UTF_16LE))
            }
        }

        fun raw(bytes: ByteArray) {
            out.write(bytes)
        }

        fun toBytes(): ByteArray = out.toByteArray()
    }

    private fun buildCleanMtfPayload(
        title: String,
        passwordEdit: String,
        includeMedia: Boolean
    ): ByteArray {
        val w = SyntheticMtfWriter()

        fun writeTaskHeader(type: Int, text: String, image: String = "", score: Int = 1, explanation: String = "") {
            w.u8(type)
            w.i32(1)
            w.str(text)
            w.str(image)
            w.str("")
            w.i32(score)
            w.i32(0)
            w.str("")
            w.str("")
            w.i32(0)
            w.str(explanation)
            w.i32(0)
            w.u8(1)
        }

        fun writeTaskTail() {
            w.i32(0)
            w.u8(0)
        }

        // Заголовок TTest
        w.str(title)
        w.str("Автор")
        w.str("")
        w.str("{\\rtf1\\ansi\\ansicpg1251{\\fonttbl{\\f0 Arial;}}\\'ce\\'ef\\'e8\\'f1\\'e0\\'ed\\'e8\\'e5}")
        w.str("")
        w.u8(0); w.str("")
        w.u8(0); w.u8(0)
        w.i32(0); w.i32(0); w.i32(0)
        repeat(12) { w.u8(0) }
        w.i32(0); w.i32(0); w.i32(0)
        w.f64(0.0); w.f64(0.0)
        w.str(passwordEdit); w.str(""); w.str(""); w.str("")

        // Шкала оценок
        w.i32(3)
        w.i32(3); w.i32(55); w.str("Удовлетворительно")
        w.i32(4); w.i32(75); w.str("Хорошо")
        w.i32(5); w.i32(90); w.str("Отлично")

        w.u8(0); w.f64(0.0); w.f64(0.0); w.str("")
        w.i32(0)
        w.u8(0)
        repeat(5) { w.i32(0); w.u8(0) }

        w.i32(6)

        // 1. SINGLE_CHOICE (RTF cp1251 + image)
        writeTaskHeader(
            type = 1,
            text = "{\\rtf1\\ansi\\ansicpg1251{\\fonttbl{\\f0 Times;}}\\'ca\\'e0\\'ea\\'ee\\'e9 \\'ee\\'f0\\'e3\\'e0\\'ed \\'ed\\'e0 \\'f1\\'f5\\'e5\\'ec\\'e5?}",
            image = if (includeMedia) "heart.png" else "",
            score = 2,
            explanation = "Пояснение"
        )
        w.i32(3); w.str("Сердце"); w.str("Печень"); w.str("")
        w.i32(3); w.i32(1); w.i32(0); w.i32(0)
        writeTaskTail()

        // 2. MULTIPLE_CHOICE
        writeTaskHeader(type = 2, text = "Выберите камеры сердца:")
        w.i32(3); w.str("Левый желудочек"); w.str("Правое предсердие"); w.str("Аорта")
        w.i32(3); w.i32(1); w.i32(1); w.i32(0)
        writeTaskTail()

        // 3. ORDERING
        writeTaskHeader(type = 3, text = "Расположите отделы кишечника по порядку:")
        w.i32(3); w.str("Толстая кишка"); w.str("Двенадцатиперстная"); w.str("Тощая кишка")
        w.i32(3); w.i32(3); w.i32(1); w.i32(2)
        writeTaskTail()

        // 4. MATCHING
        writeTaskHeader(type = 4, text = "Сопоставьте сосуд и круг кровообращения:")
        w.i32(2); w.str("Аорта"); w.str("Лёгочный ствол")
        w.i32(2); w.i32(2); w.i32(1)
        w.i32(2); w.str("Малый круг"); w.str("Большой круг")
        writeTaskTail()

        // 5. NUMBER_INPUT
        writeTaskHeader(type = 6, text = "Нормальная температура тела:")
        w.u8(1); w.f64(36.4); w.f64(37.0); w.str("°C"); w.u8(0)
        writeTaskTail()

        // 6. TEXT_INPUT
        writeTaskHeader(type = 7, text = "Крупнейшая артерия организма?")
        w.str("аорта; дуга аорты"); w.u8(0); w.u8(0)
        writeTaskTail()

        // Встроенные медиафайлы
        if (includeMedia) {
            w.i32(1)
            w.str("heart.png")
            val pngStub = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)
            w.i32(pngStub.size)
            w.raw(pngStub)
        } else {
            w.i32(0)
        }

        val inflatedBytes = w.toBytes()
        val deflatedOut = ByteArrayOutputStream()
        DeflaterOutputStream(deflatedOut, Deflater(Deflater.BEST_COMPRESSION)).use { dos ->
            dos.write(inflatedBytes)
        }

        val container = ByteArrayOutputStream().apply {
            write("MyTestX".toByteArray(StandardCharsets.UTF_16LE))
            val ver = "10.2.0.3"
            write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(ver.length).array())
            write(ver.toByteArray(StandardCharsets.UTF_16LE))
            write(deflatedOut.toByteArray())
        }.toByteArray()

        return MtfCrypto.encrypt(container)
    }

    @Test
    fun `imports synthetic mtf with 6 question types, cp1251 RTF cleanup, grading scale, and media`(@TempDir tempDir: File) = runTest {
        val mtfBytes = buildCleanMtfPayload(
            title = "Тест по анатомии",
            passwordEdit = "",
            includeMedia = true
        )

        val mediaDir = File(tempDir, "media")
        val importer = MtfImporter()
        val report = importer.import(ByteArrayInputStream(mtfBytes), "anatomy.mtf", mediaDir)

        assertEquals("Тест по анатомии", report.test.title)
        assertEquals("Описание", report.test.description)
        assertEquals(90, report.test.settings.gradeScale.grade5MinPercent)
        assertEquals(75, report.test.settings.gradeScale.grade4MinPercent)
        assertEquals(55, report.test.settings.gradeScale.grade3MinPercent)
        assertEquals(6, report.totalParsed)
        assertEquals(6, report.validCount)
        assertEquals(0, report.invalidCount)

        val q1 = report.test.questions[0]
        assertEquals(QuestionType.SINGLE_CHOICE, q1.type)
        assertEquals("Какой орган на схеме?", q1.text)
        assertEquals(2, q1.points)
        assertEquals("Пояснение", q1.explanation)
        assertEquals(2, q1.options.size)
        assertTrue(q1.options[0].isCorrect)
        assertNotNull(q1.mediaFileName)
        assertTrue(File(mediaDir, q1.mediaFileName!!).isFile)

        val q2 = report.test.questions[1]
        assertEquals(QuestionType.MULTIPLE_CHOICE, q2.type)
        assertEquals(2, q2.options.count { it.isCorrect })

        val q3 = report.test.questions[2]
        assertEquals(QuestionType.ORDERING, q3.type)
        assertEquals(listOf("Двенадцатиперстная", "Тощая кишка", "Толстая кишка"), q3.options.map { it.text })

        val q4 = report.test.questions[3]
        assertEquals(QuestionType.MATCHING, q4.type)
        assertEquals("Аорта" to "Большой круг", q4.matchingPairs[0].left to q4.matchingPairs[0].right)
        assertEquals("Лёгочный ствол" to "Малый круг", q4.matchingPairs[1].left to q4.matchingPairs[1].right)

        val q5 = report.test.questions[4]
        assertEquals(QuestionType.NUMBER_INPUT, q5.type)
        assertEquals(36.4, q5.numberRange?.min)
        assertEquals(37.0, q5.numberRange?.max)

        val q6 = report.test.questions[5]
        assertEquals(QuestionType.TEXT_INPUT, q6.type)
        assertEquals(listOf("аорта", "дуга аорты"), q6.correctTextAnswers)
    }

    @Test
    fun `refuses password protected mtf file without bypassing`(@TempDir tempDir: File) {
        val protectedBytes = buildCleanMtfPayload(
            title = "Закрытый тест",
            passwordEdit = "secret",
            includeMedia = false
        )
        val importer = MtfImporter()

        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking {
                importer.import(ByteArrayInputStream(protectedBytes), "locked.mtf", File(tempDir, "media"))
            }
        }
    }

    @Test
    fun `UniversalTestImporter detects mtf by signature even without extension`(@TempDir tempDir: File) = runTest {
        val mtfBytes = buildCleanMtfPayload(title = "Без расширения", passwordEdit = "", includeMedia = false)
        val universal = UniversalTestImporter(
            importers = listOf(MtfImporter(), JsonTestImporter(), TxtTestImporter())
        )

        val report = universal.import(
            inputStream = ByteArrayInputStream(mtfBytes),
            fileName = "telegram_download.bin",
            mediaDir = File(tempDir, "media")
        )
        assertEquals("Без расширения", report.test.title)
        assertEquals(6, report.validCount)
    }

    @Test
    fun `imports real local sample mtf if present`(@TempDir tempDir: File) = runTest {
        val candidates = listOf(
            File("../Native port (non realese)/Test_100_Lech_fak_dlya_on-line_uchebny.mtf"),
            File("Native port (non realese)/Test_100_Lech_fak_dlya_on-line_uchebny.mtf")
        )
        val sampleFile = candidates.firstOrNull { it.isFile }
        assumeTrue(sampleFile != null, "Локальный тестовый .mtf отсутствует (OK для CI)")

        val validator = QuestionValidator()
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val universal = UniversalTestImporter(
            importers = listOf(
                MtestImporter(MtestArchiveManager(json), validator),
                MtfImporter(validator),
                JsonTestImporter(json, validator),
                MoodleXmlImporter(validator),
                CsvTestImporter(validator),
                DocxTestImporter(validator = validator),
                PdfTestImporter(validator = validator),
                TxtTestImporter(validator = validator)
            ),
            validator = validator
        )

        // 1. Импорт с оригинальным именем файла
        val report = sampleFile!!.inputStream().use { input ->
            universal.import(
                inputStream = input,
                fileName = sampleFile.name,
                mediaDir = File(tempDir, "media1")
            )
        }
        assertEquals(100, report.totalParsed)
        assertEquals(100, report.validCount)
        assertEquals(0, report.invalidCount)
        assertEquals(91, report.test.settings.gradeScale.grade5MinPercent)
        assertEquals(81, report.test.settings.gradeScale.grade4MinPercent)
        assertEquals(71, report.test.settings.gradeScale.grade3MinPercent)
        assertTrue(report.test.questions.all { it.text.isNotBlank() && it.options.size >= 2 })

        // 2. Импорт без расширения (как бывает из content:// URI мессенджеров на Android)
        val opaqueReport = sampleFile.inputStream().use { input ->
            universal.import(
                inputStream = input,
                fileName = "document",
                mediaDir = File(tempDir, "media2")
            )
        }
        assertEquals(100, opaqueReport.totalParsed)
        assertEquals(100, opaqueReport.validCount)
    }
}
