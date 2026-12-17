package ru.susmu.test.core.model

import kotlinx.serialization.Serializable

/**
 * Роль пользователя в системе локального тестирования ЮУГМУ.
 */
@Serializable
enum class UserRole {
    STUDENT,
    TEACHER
}
