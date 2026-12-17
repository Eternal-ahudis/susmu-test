package ru.susmu.test.core.storage.importer

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.model.TestDocument
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

internal object EncodingDetector {

    private val CP1251: Charset = Charset.forName("windows-1251")

    fun decodeText(bytes: ByteArray): Pair<String, Charset> {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            val text = String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
            return text to StandardCharsets.UTF_8
        }
        if (bytes.size >= 2 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xFE.toByte()
        ) {
            val text = String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
            return text to StandardCharsets.UTF_16LE
        }
        if (bytes.size >= 2 &&
            bytes[0] == 0xFE.toByte() &&
            bytes[1] == 0xFF.toByte()
        ) {
            val text = String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
            return text to StandardCharsets.UTF_16BE
        }

        val utf8Decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)

        return try {
            utf8Decoder.decode(ByteBuffer.wrap(bytes)).toString() to StandardCharsets.UTF_8
        } catch (_: Exception) {
            String(bytes, CP1251) to CP1251
        }
    }
}

internal object XmlPullParserProvider {

    fun newParser(namespaceAware: Boolean = false): XmlPullParser {
        val factoryParser = runCatching {
            XmlPullParserFactory.newInstance().apply {
                isNamespaceAware = namespaceAware
            }.newPullParser()
        }.getOrNull()

        if (factoryParser != null) return factoryParser

        // Fallback для локальных JVM unit-тестов (org.kxml2.io.KXmlParser из testImplementation)
        val kxml = Class.forName("org.kxml2.io.KXmlParser")
            .getDeclaredConstructor()
            .newInstance() as XmlPullParser
        if (namespaceAware) {
            runCatching { kxml.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true) }
        }
        return kxml
    }
}

internal object ImportMediaHelper {

    private val UNSAFE_CHARS = Regex("[^a-zA-Z0-9._-]")

    fun saveMediaBytes(
        mediaDir: File,
        suggestedName: String,
        bytes: ByteArray
    ): String {
        if (!mediaDir.exists()) {
            mediaDir.mkdirs()
        }
        val base = suggestedName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .ifBlank { "media_${System.currentTimeMillis()}.bin" }
            .replace("..", "_")
            .replace(UNSAFE_CHARS, "_")

        var target = File(mediaDir, base)
        if (target.exists()) {
            val nameWithoutExt = base.substringBeforeLast('.', base)
            val ext = base.substringAfterLast('.', "")
            val suffix = if (ext.isNotEmpty()) ".$ext" else ""
            target = File(mediaDir, "${nameWithoutExt}_${System.nanoTime()}$suffix")
        }

        val canonicalRoot = mediaDir.canonicalFile
        val canonicalTarget = target.canonicalFile
        if (!canonicalTarget.path.startsWith(canonicalRoot.path + File.separator)) {
            throw SecurityException("Небезопасный путь для сохранения медиафайла: $suggestedName")
        }
        canonicalTarget.writeBytes(bytes)
        return canonicalTarget.name
    }
}

internal fun buildImportReport(
    test: TestDocument,
    validator: QuestionValidator,
    warnings: List<String> = emptyList()
): ImportReport {
    var valid = 0
    var invalid = 0
    test.questions.forEach { question ->
        if (validator.validate(question).isValid) {
            valid++
        } else {
            invalid++
        }
    }
    return ImportReport(
        test = test,
        totalParsed = test.questions.size,
        validCount = valid,
        invalidCount = invalid,
        warnings = warnings.distinct()
    )
}

internal fun String.stripExtension(): String {
    val clean = substringAfterLast('/').substringAfterLast('\\')
    val dotIdx = clean.lastIndexOf('.')
    return if (dotIdx > 0) clean.substring(0, dotIdx) else clean
}
