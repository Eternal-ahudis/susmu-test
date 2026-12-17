package ru.susmu.test.core.ai

import ru.susmu.test.core.model.Question

/**
 * Опциональный контракт ИИ-помощника для подсказок при составлении или разборе вопросов.
 */
interface AiAssistant {
    val isAvailable: Boolean
    suspend fun suggestExplanation(question: Question): String?
}

/**
 * Офлайн-реализация по умолчанию без подключения внешних ИИ-сервисов.
 */
class NoOpAiAssistant : AiAssistant {
    override val isAvailable: Boolean = false

    override suspend fun suggestExplanation(question: Question): String? = null
}
