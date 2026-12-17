package ru.susmu.test.core.storage

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.susmu.test.core.model.AnswerOption
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.model.TestDocument
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.model.TestSettings
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class MtestArchiveManagerTest {

    private val archiveManager = MtestArchiveManager()

    @Test
    fun `exportToMtest and importFromMtest round-trip manifest, test document, and media`(@TempDir tempDir: File) {
        val sourceMediaDir = File(tempDir, "src_media").apply { mkdirs() }
        val imgFile = File(sourceMediaDir, "ecg_01.png").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4, 5))
        }

        val testDoc = TestDocument(
            id = "test_cardio_1",
            title = "Кардиология: ЭКГ",
            subject = "Внутренние болезни",
            description = "Контрольный тест",
            settings = TestSettings(mode = TestMode.EXAM, timeLimitSeconds = 900),
            questions = listOf(
                Question(
                    id = "q1",
                    type = QuestionType.SINGLE_CHOICE,
                    text = "Какой зубец отражает деполяризацию предсердий?",
                    mediaFileName = imgFile.name,
                    options = listOf(
                        AnswerOption("a", "P", isCorrect = true),
                        AnswerOption("b", "T", isCorrect = false),
                        AnswerOption("c", "Все вышеперечисленные", isCorrect = false, pinToBottom = true)
                    )
                )
            ),
            createdAt = 1_700_000_000_000L,
            updatedAt = 1_700_000_001_000L
        )

        val baos = ByteArrayOutputStream()
        archiveManager.exportToMtest(
            test = testDoc,
            mediaDir = sourceMediaDir,
            outputStream = baos,
            appVersion = "0.1.0",
            exportedAt = 1_700_000_002_000L
        )
        val zipBytes = baos.toByteArray()

        // Проверяем структуру ZIP
        val entryNames = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryNames += entry.name
                entry = zis.nextEntry
            }
        }
        assertTrue("manifest.json" in entryNames)
        assertTrue("test.json" in entryNames)
        assertTrue("media/ecg_01.png" in entryNames)

        // Импортируем в новую папку
        val targetMediaDir = File(tempDir, "dst_media")
        val imported = archiveManager.importFromMtest(ByteArrayInputStream(zipBytes), targetMediaDir)

        assertEquals(1, imported.manifest.schemaVersion)
        assertEquals("0.1.0", imported.manifest.appVersion)
        assertEquals(testDoc, imported.test)
        assertEquals(1, imported.extractedMediaFiles.size)
        val extractedImg = File(targetMediaDir, "ecg_01.png")
        assertTrue(extractedImg.isFile)
        assertEquals(listOf<Byte>(1, 2, 3, 4, 5), extractedImg.readBytes().toList())
    }

    @Test
    fun `importFromMtest blocks Zip Slip traversal attacks`(@TempDir tempDir: File) {
        val maliciousZip = ByteArrayOutputStream()
        ZipOutputStream(maliciousZip).use { zip ->
            zip.putNextEntry(ZipEntry("media/../../evil.txt"))
            zip.write("pwned".toByteArray())
            zip.closeEntry()
        }

        val targetMediaDir = File(tempDir, "safe_media")
        assertThrows(SecurityException::class.java) {
            archiveManager.importFromMtest(
                inputStream = ByteArrayInputStream(maliciousZip.toByteArray()),
                targetMediaDir = targetMediaDir
            )
        }
    }
}
