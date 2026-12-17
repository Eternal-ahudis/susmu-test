package ru.susmu.test.core.storage.importer

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.susmu.test.core.model.QuestionType
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocxTestImporterTest {

    @Test
    fun `detects bold and colored options as correct and extracts embedded media`(
        @TempDir tempDir: File
    ) = runTest {
        val relsXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/ecg.png"/>
            </Relationships>
        """.trimIndent()

        // Вопрос 1: сам заголовок вопроса жирный (не должен ложно ломаться), правильный вариант б) выделен <w:b/> + картинка rId1
        // Вопрос 2: правильный вариант а) выделен красным цветом <w:color w:val="FF0000"/>
        val documentXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                        xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                        xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
              <w:body>
                <w:p>
                  <w:r><w:rPr><w:b/></w:rPr><w:t>1. Определите зубец на ЭКГ:</w:t></w:r>
                  <w:r><w:drawing><a:blip r:embed="rId1"/></w:drawing></w:r>
                </w:p>
                <w:p><w:r><w:t>а) Зубец T</w:t></w:r></w:p>
                <w:p><w:r><w:rPr><w:b/></w:rPr><w:t>б) Зубец P</w:t></w:r></w:p>
                <w:p><w:r><w:t>в) Сегмент ST</w:t></w:r></w:p>
                <w:p><w:r><w:t>2. Основной катион внеклеточной жидкости?</w:t></w:r></w:p>
                <w:p><w:r><w:rPr><w:color w:val="FF0000"/></w:rPr><w:t>а) Натрий</w:t></w:r></w:p>
                <w:p><w:r><w:t>б) Калий</w:t></w:r></w:p>
              </w:body>
            </w:document>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("word/_rels/document.xml.rels"))
            zip.write(relsXml.toByteArray(StandardCharsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(documentXml.toByteArray(StandardCharsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("word/media/ecg.png"))
            zip.write(byteArrayOf(10, 20, 30, 40))
            zip.closeEntry()
        }

        val mediaOut = File(tempDir, "media")
        val report = DocxTestImporter().import(
            inputStream = ByteArrayInputStream(baos.toByteArray()),
            fileName = "cardiology.docx",
            mediaDir = mediaOut
        )

        assertEquals(2, report.totalParsed)
        assertEquals(2, report.validCount)

        val q1 = report.test.questions[0]
        assertEquals(QuestionType.SINGLE_CHOICE, q1.type)
        assertEquals("ecg.png", q1.mediaFileName)
        assertTrue(File(mediaOut, "ecg.png").isFile)
        assertFalse(q1.options[0].isCorrect)
        assertTrue(q1.options[1].isCorrect)
        assertFalse(q1.options[2].isCorrect)

        val q2 = report.test.questions[1]
        assertTrue(q2.options[0].isCorrect)
        assertFalse(q2.options[1].isCorrect)
    }
}
