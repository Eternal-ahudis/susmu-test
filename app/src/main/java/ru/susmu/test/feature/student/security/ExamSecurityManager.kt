package ru.susmu.test.feature.student.security

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import ru.susmu.test.core.model.ViolationType

/**
 * Управляет защитой режима «Экзамен» на устройстве студента:
 * - FLAG_SECURE (запрет скриншотов и записи экрана)
 * - FLAG_KEEP_SCREEN_ON
 * - Immersive Sticky Mode
 * - Системное закрепление экрана (startLockTask / stopLockTask)
 * - Детекция FOCUS_LOST (шторка уведомлений), APP_BACKGROUNDED, SCREEN_OFF и PIN_EXITED.
 */
class ExamSecurityManager {

    @Volatile
    var isExamActive: Boolean = false
        private set

    private var violationCallback: ((ViolationType) -> Unit)? = null
    private var lockTaskObservedActive: Boolean = false
    private var lockTaskGraceUntilMs: Long = 0L

    fun activateExamMode(
        activity: Activity,
        onViolation: (ViolationType) -> Unit
    ) {
        isExamActive = true
        violationCallback = onViolation
        lockTaskObservedActive = false
        lockTaskGraceUntilMs = System.currentTimeMillis() + LOCK_PROMPT_GRACE_MS

        activity.window.addFlags(
            WindowManager.LayoutParams.FLAG_SECURE or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )

        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        val insetsController = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.hide(WindowInsetsCompat.Type.systemBars())

        runCatching {
            activity.startLockTask()
        }
        checkLockTaskState(activity)
    }

    fun deactivateExamMode(activity: Activity) {
        isExamActive = false
        violationCallback = null
        lockTaskObservedActive = false

        activity.window.clearFlags(
            WindowManager.LayoutParams.FLAG_SECURE or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )

        val insetsController = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        insetsController.show(WindowInsetsCompat.Type.systemBars())
        WindowCompat.setDecorFitsSystemWindows(activity.window, true)

        runCatching {
            activity.stopLockTask()
        }
    }

    fun onWindowFocusChanged(activity: Activity, hasFocus: Boolean) {
        if (!isExamActive) return
        if (!hasFocus) {
            if (System.currentTimeMillis() > lockTaskGraceUntilMs) {
                violationCallback?.invoke(ViolationType.FOCUS_LOST)
            }
        } else {
            checkLockTaskState(activity)
        }
    }

    fun onActivityResume(activity: Activity) {
        if (!isExamActive) return
        val insetsController = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
        checkLockTaskState(activity)
    }

    fun onActivityStop(activity: Activity) {
        if (!isExamActive) return
        val powerManager = activity.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isScreenOn = powerManager?.isInteractive ?: true
        val type = if (isScreenOn) {
            ViolationType.APP_BACKGROUNDED
        } else {
            ViolationType.SCREEN_OFF
        }
        violationCallback?.invoke(type)
    }

    private fun checkLockTaskState(activity: Activity) {
        val am = activity.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val mode = am.lockTaskModeState
        if (mode != ActivityManager.LOCK_TASK_MODE_NONE) {
            lockTaskObservedActive = true
        } else if (lockTaskObservedActive) {
            lockTaskObservedActive = false
            violationCallback?.invoke(ViolationType.PIN_EXITED)
        }
    }

    private companion object {
        const val LOCK_PROMPT_GRACE_MS = 2_500L
    }
}
