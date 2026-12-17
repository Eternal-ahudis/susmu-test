package ru.susmu.test.core.model

import kotlinx.serialization.Serializable

/**
 * Платформа клиентского устройства студента.
 */
@Serializable
enum class ClientPlatform {
    ANDROID_APK,
    WEB_IOS
}

/**
 * Доменная модель экзаменационной или тренировочной сессии на сервере преподавателя.
 */
@Serializable
data class ExamSession(
    val id: String,
    val testId: String,
    val mode: TestMode,
    val pinCode: String? = null,
    val startedAt: Long,
    val finishedAt: Long? = null,
    val isActive: Boolean = true
)

/**
 * Тип нарушения академической дисциплины во время экзамена.
 */
@Serializable
enum class ViolationType {
    APP_BACKGROUNDED,
    FOCUS_LOST,
    PIN_EXITED,
    SCREEN_OFF,
    TAB_SWITCHED
}

/**
 * Зафиксированное событие нарушения во время попытки.
 */
@Serializable
data class ViolationEvent(
    val type: ViolationType,
    val timestamp: Long,
    val questionIndex: Int
)

/**
 * Результат проверки ответа на один вопрос.
 * [needsManualReview] выставляется как «жёлтый флаг» для преподавателя при спорном синониме
 * или ответе на границе порога опечаток.
 */
@Serializable
data class QuestionCheckResult(
    val questionId: String,
    val isCorrect: Boolean,
    val earnedPoints: Int,
    val maxPoints: Int,
    val needsManualReview: Boolean = false,
    val matchReason: String = "",
    val matchedReference: String? = null,
    val questionText: String = "",
    val studentAnswer: String? = null
)

/**
 * Итоговый результат попытки студента.
 */
@Serializable
data class AttemptResult(
    val attemptId: String,
    val testId: String,
    val studentName: String,
    val studentGroup: String = "",
    val startedAt: Long,
    val finishedAt: Long,
    val earnedPoints: Int,
    val maxPoints: Int,
    val percentage: Double,
    val grade: Int,
    val passed: Boolean,
    val questionResults: List<QuestionCheckResult>,
    val violations: List<ViolationEvent> = emptyList()
) {
    val hasManualReviewItems: Boolean
        get() = questionResults.any { it.needsManualReview }
}
