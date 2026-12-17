package ru.susmu.test.core.client

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import ru.susmu.test.core.model.api.SubmitSessionRequest
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Отложенная отправка ответов и лога нарушений студента через WorkManager
 * при временном обрыве Wi-Fi в момент завершения экзамена.
 */
class PendingSubmissionWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params), KoinComponent {

    private val apiClient: StudentApiClient by inject()
    private val json: Json by inject()

    override suspend fun doWork(): Result {
        val baseUrl = inputData.getString(KEY_BASE_URL) ?: return Result.failure()
        val attemptToken = inputData.getString(KEY_ATTEMPT_TOKEN) ?: return Result.failure()
        val payloadPath = inputData.getString(KEY_PAYLOAD_PATH) ?: return Result.failure()

        val payloadFile = File(payloadPath)
        if (!payloadFile.isFile) {
            return Result.success()
        }

        val request = runCatching {
            json.decodeFromString<SubmitSessionRequest>(payloadFile.readText())
        }.getOrElse {
            payloadFile.delete()
            return Result.failure()
        }

        return try {
            apiClient.submitAttempt(
                baseUrl = baseUrl,
                attemptToken = attemptToken,
                request = request
            )
            payloadFile.delete()
            Result.success()
        } catch (ex: ApiCallException) {
            // Ошибка уровня протокола (например, 401/409) не исправится повтором
            if (ex.statusCode in 400..499) {
                payloadFile.delete()
                Result.failure()
            } else {
                Result.retry()
            }
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_ATTEMPT_TOKEN = "attempt_token"
        private const val KEY_PAYLOAD_PATH = "payload_path"

        fun enqueue(
            context: Context,
            baseUrl: String,
            attemptToken: String,
            request: SubmitSessionRequest,
            json: Json
        ) {
            val dir = File(context.filesDir, "pending_submissions").apply {
                if (!exists()) mkdirs()
            }
            val safeAttemptId = request.attemptId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val file = File(dir, "$safeAttemptId.json")
            file.writeText(json.encodeToString(request))

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val workRequest = OneTimeWorkRequestBuilder<PendingSubmissionWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.SECONDS)
                .setInputData(
                    workDataOf(
                        KEY_BASE_URL to baseUrl,
                        KEY_ATTEMPT_TOKEN to attemptToken,
                        KEY_PAYLOAD_PATH to file.absolutePath
                    )
                )
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                "pending_submit_$safeAttemptId",
                ExistingWorkPolicy.REPLACE,
                workRequest
            )
        }
    }
}
