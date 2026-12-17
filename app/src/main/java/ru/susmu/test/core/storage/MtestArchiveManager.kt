package ru.susmu.test.core.storage

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.susmu.test.core.model.TestDocument
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Манифест контейнера `.mtest`.
 */
@Serializable
data class MtestManifest(
    val schemaVersion: Int = MtestArchiveManager.CURRENT_SCHEMA_VERSION,
    val appVersion: String,
    val exportedAt: Long
)

/**
 * Результат импорта архива `.mtest`.
 */
data class MtestImportResult(
    val manifest: MtestManifest,
    val test: TestDocument,
    val extractedMediaFiles: List<File>
)

/**
 * Упаковщик и распаковщик архивов `.mtest` (ZIP: `manifest.json`, `test.json`, `media/`).
 */
class MtestArchiveManager(
    private val json: Json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
) {

    fun exportToMtest(
        test: TestDocument,
        mediaDir: File?,
        outputStream: OutputStream,
        appVersion: String = DEFAULT_APP_VERSION,
        exportedAt: Long = System.currentTimeMillis()
    ) {
        val manifest = MtestManifest(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            appVersion = appVersion,
            exportedAt = exportedAt
        )

        ZipOutputStream(outputStream.buffered()).use { zip ->
            writeJsonEntry(zip, MANIFEST_ENTRY, json.encodeToString(manifest))
            writeJsonEntry(zip, TEST_ENTRY, json.encodeToString(test))

            // Создаём директорию media/ в архиве и упаковываем уникальные медиафайлы вопросов
            zip.putNextEntry(ZipEntry(MEDIA_PREFIX))
            zip.closeEntry()

            if (mediaDir != null && mediaDir.isDirectory) {
                val exportedNames = linkedSetOf<String>()
                for (question in test.questions) {
                    val fileName = question.mediaFileName?.trim().orEmpty()
                    if (fileName.isEmpty() || !exportedNames.add(fileName)) continue

                    validateSingleFileName(fileName)
                    val sourceFile = File(mediaDir, fileName)
                    val canonicalRoot = mediaDir.canonicalFile
                    val canonicalSource = sourceFile.canonicalFile
                    if (!canonicalSource.path.startsWith(canonicalRoot.path + File.separator)) {
                        throw SecurityException("Небезопасный путь к медиафайлу: $fileName")
                    }
                    if (canonicalSource.isFile) {
                        zip.putNextEntry(ZipEntry("$MEDIA_PREFIX$fileName"))
                        canonicalSource.inputStream().use { input ->
                            input.copyTo(zip)
                        }
                        zip.closeEntry()
                    }
                }
            }
        }
    }

    fun importFromMtest(
        inputStream: InputStream,
        targetMediaDir: File
    ): MtestImportResult {
        if (!targetMediaDir.exists()) {
            targetMediaDir.mkdirs()
        }
        val canonicalMediaRoot = targetMediaDir.canonicalFile

        var manifest: MtestManifest? = null
        var testDocument: TestDocument? = null
        val extractedMedia = mutableListOf<File>()

        ZipInputStream(inputStream.buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val entryName = entry.name
                validateZipEntryName(entryName)

                if (!entry.isDirectory) {
                    when {
                        entryName == MANIFEST_ENTRY -> {
                            val raw = zip.readBytes().toString(StandardCharsets.UTF_8)
                            manifest = json.decodeFromString<MtestManifest>(raw)
                        }

                        entryName == TEST_ENTRY -> {
                            val raw = zip.readBytes().toString(StandardCharsets.UTF_8)
                            testDocument = json.decodeFromString<TestDocument>(raw)
                        }

                        entryName.startsWith(MEDIA_PREFIX) -> {
                            val relativeMediaPath = entryName.removePrefix(MEDIA_PREFIX)
                            if (relativeMediaPath.isNotEmpty()) {
                                val targetFile = File(canonicalMediaRoot, relativeMediaPath)
                                val canonicalTarget = targetFile.canonicalFile
                                val expectedPrefix = canonicalMediaRoot.path + File.separator
                                if (!canonicalTarget.path.startsWith(expectedPrefix)) {
                                    throw SecurityException("Обнаружена попытка Zip Slip в пути: $entryName")
                                }
                                canonicalTarget.parentFile?.mkdirs()
                                canonicalTarget.outputStream().use { output ->
                                    zip.copyTo(output)
                                }
                                extractedMedia += canonicalTarget
                            }
                        }
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        val resolvedManifest = manifest
            ?: throw IllegalArgumentException("Архив .mtest не содержит $MANIFEST_ENTRY")
        if (resolvedManifest.schemaVersion != CURRENT_SCHEMA_VERSION) {
            throw IllegalArgumentException(
                "Неподдерживаемая версия схемы .mtest: ${resolvedManifest.schemaVersion}"
            )
        }
        val resolvedTest = testDocument
            ?: throw IllegalArgumentException("Архив .mtest не содержит $TEST_ENTRY")

        return MtestImportResult(
            manifest = resolvedManifest,
            test = resolvedTest,
            extractedMediaFiles = extractedMedia
        )
    }

    private fun writeJsonEntry(zip: ZipOutputStream, entryName: String, content: String) {
        zip.putNextEntry(ZipEntry(entryName))
        zip.write(content.toByteArray(StandardCharsets.UTF_8))
        zip.closeEntry()
    }

    private fun validateSingleFileName(fileName: String) {
        if (fileName.contains("..") ||
            fileName.contains('/') ||
            fileName.contains('\\') ||
            fileName.contains(':')
        ) {
            throw SecurityException("Недопустимое имя медиафайла: $fileName")
        }
    }

    private fun validateZipEntryName(entryName: String) {
        if (entryName.isBlank() ||
            entryName.startsWith("/") ||
            entryName.startsWith("\\") ||
            entryName.contains('\\') ||
            entryName.contains(':') ||
            entryName.split('/').any { it == ".." }
        ) {
            throw SecurityException("Обнаружена попытка Zip Slip в записи архива: $entryName")
        }
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        const val DEFAULT_APP_VERSION = "0.1.0"
        const val MANIFEST_ENTRY = "manifest.json"
        const val TEST_ENTRY = "test.json"
        const val MEDIA_PREFIX = "media/"
    }
}
