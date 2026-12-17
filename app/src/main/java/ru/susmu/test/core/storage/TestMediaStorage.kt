package ru.susmu.test.core.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Управляет медиафайлами тестов: хранит изображения по папкам тестов,
 * сжимает прикрепляемые фото до 1280px в формате WebP и переносит временные файлы импорта.
 */
class TestMediaStorage(
    private val context: Context
) {

    fun getMediaDir(testId: String): File {
        val safeId = sanitizeId(testId)
        return File(context.filesDir, "test_media/$safeId").apply {
            if (!exists()) mkdirs()
        }
    }

    fun createImportStagingDir(): File {
        return File(context.cacheDir, "import_staging/${UUID.randomUUID()}").apply {
            if (!exists()) mkdirs()
        }
    }

    fun getMediaFile(testId: String, fileName: String): File? {
        if (fileName.isBlank() || fileName.contains("..") || fileName.contains('/') || fileName.contains('\\')) {
            return null
        }
        val file = File(getMediaDir(testId), fileName)
        return file.takeIf { it.isFile }
    }

    /**
     * Сжимает изображение из [uri] до максимальной стороны 1280px в формат WebP
     * и сохраняет его в директорию медиа теста [testId].
     */
    suspend fun compressAndSaveImage(uri: Uri, testId: String): String = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        } ?: error("Не удалось открыть выбранное изображение")

        val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_DIMENSION_PX)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: error("Не удалось декодировать изображение")

        val scaled = scaleDownIfNeeded(decoded, MAX_DIMENSION_PX)
        if (scaled !== decoded) {
            decoded.recycle()
        }

        val targetName = "img_${UUID.randomUUID().toString().take(10)}.webp"
        val targetFile = File(getMediaDir(testId), targetName)
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }

        targetFile.outputStream().use { output ->
            scaled.compress(format, WEBP_QUALITY, output)
        }
        scaled.recycle()
        targetName
    }

    fun moveStagingMediaToTest(stagingDir: File, targetTestId: String) {
        if (!stagingDir.isDirectory) return
        val targetDir = getMediaDir(targetTestId)
        stagingDir.listFiles()?.forEach { file ->
            if (file.isFile) {
                file.copyTo(File(targetDir, file.name), overwrite = true)
            }
        }
        stagingDir.deleteRecursively()
    }

    fun copyMediaToTest(sourceTestId: String, targetTestId: String) {
        val sourceDir = getMediaDir(sourceTestId)
        if (!sourceDir.isDirectory) return
        val targetDir = getMediaDir(targetTestId)
        sourceDir.listFiles()?.forEach { file ->
            if (file.isFile) {
                file.copyTo(File(targetDir, file.name), overwrite = true)
            }
        }
    }

    fun deleteTestMedia(testId: String) {
        val dir = File(context.filesDir, "test_media/${sanitizeId(testId)}")
        if (dir.exists()) {
            dir.deleteRecursively()
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        if (width > maxDim || height > maxDim) {
            var halfW = width / 2
            var halfH = height / 2
            while (halfW / inSampleSize >= maxDim && halfH / inSampleSize >= maxDim) {
                inSampleSize *= 2
                halfW = width / 2
                halfH = height / 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val maxSide = max(bitmap.width, bitmap.height)
        if (maxSide <= maxDim || maxSide <= 0) return bitmap
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val newW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val newH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }

    private fun sanitizeId(id: String): String =
        id.replace(Regex("[^a-zA-Z0-9_-]"), "_")

    private companion object {
        const val MAX_DIMENSION_PX = 1280
        const val WEBP_QUALITY = 82
    }
}
