package ru.susmu.test.feature.editor

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PendingImportFile(
    val uri: Uri,
    val fileName: String
)

/**
 * Временный держатель файла, выбранного через проводник Android,
 * для передачи в экран предпросмотра импорта.
 */
class PendingImportHolder {
    private val _pending = MutableStateFlow<PendingImportFile?>(null)
    val pending: StateFlow<PendingImportFile?> = _pending.asStateFlow()

    fun set(uri: Uri, fileName: String) {
        _pending.value = PendingImportFile(uri = uri, fileName = fileName)
    }

    fun clear() {
        _pending.value = null
    }
}
