package ru.susmu.test.core.storage

import android.content.Context
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Хранилище 4-значного PIN-кода для защиты входа в режим преподавателя.
 */
interface TeacherPinStore {
    fun isPinSet(): Boolean
    fun savePin(pin: String)
    fun verifyPin(pin: String): Boolean
}

/**
 * Локальная реализация [TeacherPinStore] поверх SharedPreferences с солёным SHA-256 хешем.
 */
class SharedPreferencesTeacherPinStore(
    context: Context
) : TeacherPinStore {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun isPinSet(): Boolean {
        return !prefs.getString(KEY_HASH, null).isNullOrBlank() &&
            !prefs.getString(KEY_SALT, null).isNullOrBlank()
    }

    override fun savePin(pin: String) {
        require(pin.length == 4 && pin.all { it.isDigit() }) {
            "PIN-код должен состоять из 4 цифр"
        }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val saltEncoded = Base64.getEncoder().encodeToString(salt)
        val hashEncoded = hashPin(pin, salt)

        prefs.edit()
            .putString(KEY_SALT, saltEncoded)
            .putString(KEY_HASH, hashEncoded)
            .apply()
    }

    override fun verifyPin(pin: String): Boolean {
        if (pin.length != 4 || !pin.all { it.isDigit() }) return false
        val saltEncoded = prefs.getString(KEY_SALT, null) ?: return false
        val expectedHash = prefs.getString(KEY_HASH, null) ?: return false

        val salt = Base64.getDecoder().decode(saltEncoded)
        val actualHash = hashPin(pin, salt)
        return MessageDigest.isEqual(
            actualHash.toByteArray(StandardCharsets.UTF_8),
            expectedHash.toByteArray(StandardCharsets.UTF_8)
        )
    }

    private fun hashPin(pin: String, salt: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        digest.update(pin.toByteArray(StandardCharsets.UTF_8))
        return Base64.getEncoder().encodeToString(digest.digest())
    }

    private companion object {
        const val PREFS_NAME = "susmu_teacher_pin_prefs"
        const val KEY_SALT = "pin_salt"
        const val KEY_HASH = "pin_hash"
    }
}
