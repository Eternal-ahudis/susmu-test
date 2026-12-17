package ru.susmu.test.core.server

import android.content.Context

/**
 * Провайдер статических файлов веб-клиента для маршрутов GET / и GET /assets.
 */
fun interface WebAssetProvider {
    fun readAsset(relativePath: String): ByteArray?
}

/**
 * Читает файлы веб-клиента из `assets/web/` Android-пакета с защитой от path traversal.
 */
class AndroidWebAssetProvider(
    private val context: Context
) : WebAssetProvider {

    override fun readAsset(relativePath: String): ByteArray? {
        val cleaned = relativePath.trimStart('/')
        if (cleaned.isBlank() || cleaned.contains("..") || cleaned.contains('\\')) {
            return null
        }
        return runCatching {
            context.assets.open("web/$cleaned").use { it.readBytes() }
        }.getOrNull()
    }
}
