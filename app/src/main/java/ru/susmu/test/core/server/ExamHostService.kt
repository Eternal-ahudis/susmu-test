package ru.susmu.test.core.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.koin.android.ext.android.inject
import ru.susmu.test.MainActivity
import ru.susmu.test.R
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.storage.TestMediaStorage
import ru.susmu.test.core.storage.repository.TestRepository

/**
 * ForegroundService на устройстве преподавателя, удерживающий Ktor Server (CIO),
 * WakeLock, WifiLock, NSD-регистрацию и постоянное уведомление с кнопкой «Остановить».
 */
class ExamHostService : Service() {

    private val localTestServer: LocalTestServer by inject()
    private val controller: ExamSessionController by inject()
    private val testRepository: TestRepository by inject()
    private val mediaStorage: TestMediaStorage by inject()
    private val nsdRegistrar: NsdServiceRegistrar by inject()

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var notificationJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopHosting()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val testId = intent.getStringExtra(EXTRA_TEST_ID)
                val modeOverride = intent.getStringExtra(EXTRA_MODE)
                    ?.let { runCatching { TestMode.valueOf(it) }.getOrNull() }
                if (testId.isNullOrBlank()) {
                    stopHosting()
                    return START_NOT_STICKY
                }
                startForegroundWithCount(connectedCount = 0)
                startHosting(testId, modeOverride)
            }
        }
        return START_NOT_STICKY
    }

    private fun startHosting(testId: String, modeOverride: TestMode?) {
        acquireLocks()

        serviceScope.launch {
            val loadedTest = testRepository.getTestDocument(testId)
            if (loadedTest == null) {
                stopHosting()
                return@launch
            }
            val test = if (modeOverride != null) {
                loadedTest.copy(settings = loadedTest.settings.copy(mode = modeOverride))
            } else {
                loadedTest
            }

            val boundPort = localTestServer.start()
            val localIp = LocalNetworkInfo.findLocalIpv4Address()
            val mediaDir = mediaStorage.getMediaDir(test.id)

            val sessionState = controller.startSession(
                test = test,
                mediaDir = mediaDir,
                hostIp = localIp,
                port = boundPort
            )

            nsdRegistrar.register(
                serviceName = "SusmuTest-${sessionState.pinCode}",
                port = boundPort
            )

            notificationJob?.cancel()
            notificationJob = launch {
                controller.state.collectLatest { state ->
                    if (state.isRunning) {
                        updateNotification(state.connectedCount)
                    }
                }
            }
        }
    }

    private fun stopHosting() {
        notificationJob?.cancel()
        notificationJob = null

        nsdRegistrar.unregister()
        runCatching {
            runBlocking { controller.stopSession() }
        }
        localTestServer.stop()
        releaseLocks()

        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun acquireLocks() {
        if (wakeLock == null) {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "SusmuTest::ExamHostWakeLock"
            ).apply {
                setReferenceCounted(false)
                acquire(MAX_WAKE_LOCK_MS)
            }
        }

        if (wifiLock == null) {
            val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                @Suppress("DEPRECATION")
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wifiManager.createWifiLock(mode, "SusmuTest::ExamHostWifiLock").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseLocks() {
        runCatching {
            wakeLock?.let { if (it.isHeld) it.release() }
        }
        wakeLock = null

        runCatching {
            wifiLock?.let { if (it.isHeld) it.release() }
        }
        wifiLock = null
    }

    private fun startForegroundWithCount(connectedCount: Int) {
        val notification = buildNotification(connectedCount)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun updateNotification(connectedCount: Int) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(connectedCount))
    }

    private fun buildNotification(connectedCount: Int): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            stopIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_susmu_logo)
            .setContentTitle(getString(R.string.host_notification_title))
            .setContentText(getString(R.string.host_notification_text, connectedCount))
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, getString(R.string.action_stop), stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.host_notification_channel),
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        notificationJob?.cancel()
        nsdRegistrar.unregister()
        localTestServer.stop()
        releaseLocks()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "ru.susmu.test.action.START_EXAM_HOST"
        const val ACTION_STOP = "ru.susmu.test.action.STOP_EXAM_HOST"
        const val EXTRA_TEST_ID = "extra_test_id"
        const val EXTRA_MODE = "extra_mode"

        private const val CHANNEL_ID = "susmu_exam_host_channel"
        private const val NOTIFICATION_ID = 1001
        private const val MAX_WAKE_LOCK_MS = 4 * 60 * 60 * 1000L

        fun startIntent(context: Context, testId: String, mode: TestMode? = null): Intent =
            Intent(context, ExamHostService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TEST_ID, testId)
                if (mode != null) putExtra(EXTRA_MODE, mode.name)
            }

        fun stopIntent(context: Context): Intent =
            Intent(context, ExamHostService::class.java).apply {
                action = ACTION_STOP
            }
    }
}
