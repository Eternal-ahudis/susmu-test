package ru.susmu.test.feature.admin.report

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import ru.susmu.test.R
import ru.susmu.test.core.model.ClientPlatform
import ru.susmu.test.core.storage.mapper.AttemptRecord
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Экспортёр ведомости результатов тестирования в CSV (UTF-8 с BOM для Excel)
 * с отправкой через системный диалог Android и [FileProvider].
 */
class SessionReportExporter {

    fun formatCsvBytes(attempts: List<AttemptRecord>): ByteArray {
        val sb = StringBuilder()
        sb.appendLine("ФИО;Группа;Устройство;Баллы;Макс. баллы;Процент;Оценка;Время (мин);Нарушения")

        attempts.forEach { record ->
            val res = record.result
            val deviceLabel = when (record.clientPlatform) {
                ClientPlatform.ANDROID_APK -> "Приложение"
                ClientPlatform.WEB_IOS -> "Браузер"
            }
            val durationMin = ((res.finishedAt - res.startedAt).coerceAtLeast(0L) / 60_000.0)
            val durationStr = String.format(Locale.US, "%.1f", durationMin)
            val percentStr = String.format(Locale.US, "%.1f", res.percentage)

            val row = listOf(
                escapeCsvCell(res.studentName),
                escapeCsvCell(res.studentGroup),
                escapeCsvCell(deviceLabel),
                res.earnedPoints.toString(),
                res.maxPoints.toString(),
                percentStr,
                res.grade.toString(),
                durationStr,
                res.violations.size.toString()
            ).joinToString(";")
            sb.appendLine(row)
        }

        val baos = ByteArrayOutputStream()
        // UTF-8 BOM для корректного открытия кириллицы в Microsoft Excel
        baos.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
        baos.write(sb.toString().toByteArray(StandardCharsets.UTF_8))
        return baos.toByteArray()
    }

    fun writeReportFile(
        context: Context,
        sessionTitle: String,
        attempts: List<AttemptRecord>
    ): File {
        val reportsDir = File(context.cacheDir, "reports").apply {
            if (!exists()) mkdirs()
        }
        val safeTitle = sessionTitle
            .replace(Regex("[^\\p{L}\\p{Nd}_-]+"), "_")
            .trim('_')
            .ifBlank { "vedomost" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val file = File(reportsDir, "${safeTitle}_$stamp.csv")
        file.writeBytes(formatCsvBytes(attempts))
        return file
    }

    fun createShareIntent(
        context: Context,
        sessionTitle: String,
        attempts: List<AttemptRecord>
    ): Intent {
        val file = writeReportFile(context, sessionTitle, attempts)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, sessionTitle)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, context.getString(R.string.history_report_share_title))
    }

    private fun escapeCsvCell(raw: String): String {
        val needsQuotes = raw.contains(';') || raw.contains('"') || raw.contains('\n') || raw.contains('\r')
        return if (needsQuotes) {
            "\"${raw.replace("\"", "\"\"")}\""
        } else {
            raw
        }
    }
}
