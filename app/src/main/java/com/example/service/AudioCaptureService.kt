package com.example.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.audio.SystemAudioCaptureEngine
import com.example.data.CaptureRuntimeState
import com.example.data.MediaStoreRecordingRepository
import com.example.data.SettingsRepository
import com.example.model.AudioSourceOption
import com.example.model.CaptureState
import com.example.util.Formatters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class AudioCaptureService : Service() {

    companion object {
        const val ACTION_START_CAPTURE = "com.example.action.START_CAPTURE"
        const val ACTION_START_ARMED_CAPTURE = "com.example.action.START_ARMED_CAPTURE"
        const val ACTION_START_MIC_CAPTURE = "com.example.action.START_MIC_CAPTURE"
        const val ACTION_STOP_CAPTURE = "com.example.action.STOP_CAPTURE"
        const val ACTION_RELEASE_SESSION = "com.example.action.RELEASE_SESSION"
        private const val EXTRA_RESULT_CODE = "extra_result_code"
        private const val EXTRA_RESULT_DATA = "extra_result_data"
        private const val CHANNEL_ID = "wavecap_capture_channel"
        private const val NOTIFICATION_ID = 4101

        fun startCapture(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, AudioCaptureService::class.java).apply {
                action = ACTION_START_CAPTURE
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun startArmedCapture(context: Context) {
            val intent = Intent(context, AudioCaptureService::class.java).apply {
                action = ACTION_START_ARMED_CAPTURE
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun startMicCapture(context: Context) {
            val intent = Intent(context, AudioCaptureService::class.java).apply {
                action = ACTION_START_MIC_CAPTURE
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopCapture(context: Context) {
            val intent = Intent(context, AudioCaptureService::class.java).apply {
                action = ACTION_STOP_CAPTURE
            }
            context.startService(intent)
        }

        fun releaseSession(context: Context) {
            val intent = Intent(context, AudioCaptureService::class.java).apply {
                action = ACTION_RELEASE_SESSION
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var recordingRepository: MediaStoreRecordingRepository
    private val captureEngine = SystemAudioCaptureEngine()

    private var mediaProjection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var captureJob: Job? = null
    private var notificationUpdateJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(applicationContext)
        recordingRepository = MediaStoreRecordingRepository(applicationContext)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_CAPTURE -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                if (resultCode == Activity.RESULT_OK && resultData != null) {
                    beginCaptureSession(resultCode = resultCode, resultData = resultData, reuseExistingProjection = false)
                } else {
                    CaptureRuntimeState.updateCaptureState(
                        CaptureState.Error("System audio capture permission was not granted.")
                    )
                    if (mediaProjection == null) stopSelf()
                }
            }
            ACTION_START_ARMED_CAPTURE -> {
                if (mediaProjection != null) {
                    beginCaptureSession(resultCode = null, resultData = null, reuseExistingProjection = true)
                } else {
                    CapturePromptActivity.launch(this)
                }
            }
            ACTION_START_MIC_CAPTURE -> {
                beginCaptureSession(resultCode = null, resultData = null, reuseExistingProjection = false)
            }
            ACTION_STOP_CAPTURE -> {
                stopCaptureSession(keepArmedIfConfigured = true)
            }
            ACTION_RELEASE_SESSION -> {
                captureEngine.requestStop()
                captureJob?.cancel()
                cleanupProjectionAndStop()
            }
        }
        return START_STICKY
    }

    private fun beginCaptureSession(
        resultCode: Int?,
        resultData: Intent?,
        reuseExistingProjection: Boolean
    ) {
        captureJob?.cancel()
        captureEngine.reset()

        captureJob = serviceScope.launch {
            val settings = settingsRepository.settingsFlow.first()
            val source = if (resultCode == null && !reuseExistingProjection && settings.audioSource.requiresMediaProjection) {
                AudioSourceOption.MICROPHONE
            } else {
                settings.audioSource
            }

            if (source.requiresMediaProjection && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                CaptureRuntimeState.updateCaptureState(
                    CaptureState.Error("System audio capture requires Android 10 (API 29) or higher.")
                )
                if (mediaProjection == null) stopSelf()
                return@launch
            }

            val initialNotification = buildRecordingNotification("Initializing ${source.shortLabel.lowercase()} capture…")
            startForegroundWithType(source, initialNotification)

            var projection: MediaProjection? = mediaProjection
            if (source.requiresMediaProjection) {
                if (!reuseExistingProjection || projection == null) {
                    // Clean up any stale projection before creating a fresh one
                    releaseProjectionOnly()
                    val projectionManager = getSystemService(MediaProjectionManager::class.java)
                    projection = if (resultCode != null && resultData != null) {
                        projectionManager.getMediaProjection(resultCode, resultData)
                    } else {
                        null
                    }
                    if (projection == null) {
                        CaptureRuntimeState.updateCaptureState(
                            CaptureState.Error("Could not obtain MediaProjection session.")
                        )
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return@launch
                    }

                    mediaProjection = projection
                    val callback = object : MediaProjection.Callback() {
                        override fun onStop() {
                            // System or status bar chip revoked MediaProjection
                            CaptureRuntimeState.setProjectionArmed(false)
                            mediaProjection = null
                            projectionCallback = null
                            captureEngine.requestStop()
                        }
                    }
                    projectionCallback = callback
                    projection.registerCallback(callback, Handler(Looper.getMainLooper()))
                }
                CaptureRuntimeState.setProjectionArmed(true)
            }

            val targetFolder = recordingRepository.buildTargetFolderDisplay(settings.organizeByDate)
            CaptureRuntimeState.updateCaptureState(
                CaptureState.Capturing(
                    elapsedMs = 0L,
                    capturedBytes = 0L,
                    format = settings.format,
                    source = source,
                    targetFolderDisplay = targetFolder,
                    spectrumLevels = List(32) { 0.06f },
                    peakLevel = 0.06f
                )
            )

            startNotificationTicker(settings.format.shortLabel, targetFolder)

            var tempResultFile: File? = null
            try {
                val effectiveSettings = settings.copy(audioSource = source)
                val result = captureEngine.captureAudio(
                    context = applicationContext,
                    cacheDir = cacheDir,
                    mediaProjection = projection,
                    settings = effectiveSettings,
                    targetFolderDisplay = targetFolder
                )
                tempResultFile = result.tempFile

                withContext(NonCancellable) {
                    CaptureRuntimeState.updateCaptureState(CaptureState.Finalizing)
                    val saveOutcome = recordingRepository.saveTempFileToMusicStore(
                        tempFile = result.tempFile,
                        format = result.format,
                        organizeByDate = settings.organizeByDate,
                        durationMs = result.durationMs,
                        createdAtMillis = result.startedAtMillis
                    )
                    saveOutcome.onSuccess { savedRelativePath ->
                        CaptureRuntimeState.notifyRecordingSaved(savedRelativePath)
                        CaptureRuntimeState.updateCaptureState(CaptureState.Idle)
                    }.onFailure { err ->
                        CaptureRuntimeState.updateCaptureState(
                            CaptureState.Error(err.message ?: "Failed to save recording to Music folder.")
                        )
                    }
                }
            } catch (_: CancellationException) {
                withContext(NonCancellable) {
                    CaptureRuntimeState.updateCaptureState(CaptureState.Idle)
                }
            } catch (t: Throwable) {
                withContext(NonCancellable) {
                    CaptureRuntimeState.updateCaptureState(
                        CaptureState.Error(t.message ?: "Audio capture encountered an error.")
                    )
                }
            } finally {
                withContext(NonCancellable) {
                    runCatching { tempResultFile?.delete() }
                    notificationUpdateJob?.cancel()
                    val latestSettings = settingsRepository.settingsFlow.first()
                    if (latestSettings.keepSessionAlive && mediaProjection != null) {
                        // Keep MediaProjection token alive in standby so future recordings never prompt!
                        CaptureRuntimeState.setProjectionArmed(true)
                        val manager = getSystemService(NotificationManager::class.java)
                        manager.notify(NOTIFICATION_ID, buildStandbyNotification())
                    } else {
                        cleanupProjectionAndStop()
                    }
                }
            }
        }
    }

    private fun startForegroundWithType(source: AudioSourceOption, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val fgsType = when {
                mediaProjection != null && !source.requiresMediaProjection ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                source == AudioSourceOption.SYSTEM_ONLY ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                !source.requiresMediaProjection ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                else ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            startForeground(NOTIFICATION_ID, notification, fgsType)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startNotificationTicker(formatLabel: String, targetFolder: String) {
        notificationUpdateJob?.cancel()
        notificationUpdateJob = serviceScope.launch {
            val manager = getSystemService(NotificationManager::class.java)
            CaptureRuntimeState.captureState.collect { state ->
                if (state is CaptureState.Capturing) {
                    val time = Formatters.formatDuration(state.elapsedMs)
                    val size = Formatters.formatBytes(state.capturedBytes)
                    val text = "${state.source.shortLabel} • $formatLabel • $time • $size → $targetFolder"
                    manager.notify(NOTIFICATION_ID, buildRecordingNotification(text))
                }
            }
        }
    }

    private fun stopCaptureSession(keepArmedIfConfigured: Boolean) {
        notificationUpdateJob?.cancel()
        if (captureJob?.isActive == true) {
            captureEngine.requestStop()
        } else if (!keepArmedIfConfigured || mediaProjection == null) {
            cleanupProjectionAndStop()
        }
    }

    private fun releaseProjectionOnly() {
        projectionCallback?.let { cb ->
            runCatching { mediaProjection?.unregisterCallback(cb) }
        }
        projectionCallback = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        CaptureRuntimeState.setProjectionArmed(false)
    }

    private fun cleanupProjectionAndStop() {
        notificationUpdateJob?.cancel()
        releaseProjectionOnly()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_capture),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Displays active audio recording status and instant capture standby"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildRecordingNotification(contentText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AudioCaptureService::class.java).apply { action = ACTION_STOP_CAPTURE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_recording_title))
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_stat_wavecap)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(
                android.R.drawable.ic_media_pause,
                getString(R.string.action_stop),
                stopIntent
            )
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun buildStandbyNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val recordNowIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, AudioCaptureService::class.java).apply { action = ACTION_START_ARMED_CAPTURE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val releaseIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, AudioCaptureService::class.java).apply { action = ACTION_RELEASE_SESSION },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("WaveCap Instant Capture Ready")
            .setContentText("Session armed — record anytime without screen prompts.")
            .setSmallIcon(R.drawable.ic_stat_wavecap)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(
                android.R.drawable.ic_btn_speak_now,
                getString(R.string.action_record),
                recordNowIntent
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Disconnect",
                releaseIntent
            )
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    override fun onDestroy() {
        captureEngine.requestStop()
        releaseProjectionOnly()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
