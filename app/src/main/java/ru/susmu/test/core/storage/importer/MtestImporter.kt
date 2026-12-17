package ru.susmu.test.core.storage.importer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.storage.MtestArchiveManager
import java.io.File
import java.io.InputStream

/**
 * Импортёр фирменного контейнерного формата `.mtest` через [MtestArchiveManager].
 */
class MtestImporter(
    private val archiveManager: MtestArchiveManager,
    private val validator: QuestionValidator
) : TestFormatImporter {

    override fun supports(extension: String): Boolean =
        extension.equals("mtest", ignoreCase = true)

    override suspend fun import(
        inputStream: InputStream,
        fileName: String,
        mediaDir: File
    ): ImportReport = withContext(Dispatchers.IO) {
        val result = archiveManager.importFromMtest(inputStream, mediaDir)
        buildImportReport(
            test = result.test,
            validator = validator
        )
    }
}
