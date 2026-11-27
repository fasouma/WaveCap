package com.example.service

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.CaptureRuntimeState
import com.example.data.SettingsRepository
import com.example.model.CaptureState
import com.example.util.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

class OverlayControlService : Service() {

    companion object {
        const val ACTION_SHOW = "com.example.action.OVERLAY_SHOW"
        const val ACTION_HIDE = "com.example.action.OVERLAY_HIDE"
        private const val CHANNEL_ID = "wavecap_overlay_channel"
        private const val NOTIFICATION_ID = 4102

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, OverlayControlService::class.java).apply {
                action = ACTION_SHOW
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, OverlayControlService::class.java).apply {
                action = ACTION_HIDE
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private lateinit var settingsRepository: SettingsRepository

    private var overlayView: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var dotView: View? = null
    private var labelView: TextView? = null
    private var actionIconView: ImageView? = null
    private var pulseAnimator: ObjectAnimator? = null
    private var pillBg: GradientDrawable? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        settingsRepository = SettingsRepository(applicationContext)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> {
                serviceScope.launch {
                    settingsRepository.setOverlayEnabled(false)
                }
                removeOverlay()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            else -> {
                if (!Settings.canDrawOverlays(this)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startOverlayForeground()
                showOverlayIfNeeded()
                observeCaptureState()
            }
        }
        return START_STICKY
    }

    private fun startOverlayForeground() {
        val notification = buildOverlayNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showOverlayIfNeeded() {
        if (overlayView != null) return

        val density = resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()

        val background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(28).toFloat()
            setColor(Color.parseColor("#EA131822"))
            setStroke(dp(1), Color.parseColor("#55FF5A4E"))
        }
        pillBg = background

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(10), dp(10))
            this.background = background
            elevation = dp(10).toFloat()
        }

        // Status indicator dot
        val dotDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#FF5A4E"))
        }
        val dot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply {
                marginEnd = dp(8)
            }
            this.background = dotDrawable
        }
        dotView = dot

        // Primary toggle area (Record / Stop + Timer)
        val statusLabel = TextView(this).apply {
            text = "REC"
            setTextColor(Color.parseColor("#F3F6FC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.MONOSPACE
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(8)
            }
        }
        labelView = statusLabel

        val actionIcon = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_btn_speak_now)
            setColorFilter(Color.parseColor("#FF5A4E"))
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                marginEnd = dp(6)
            }
            contentDescription = "Toggle recording"
        }
        actionIconView = actionIcon

        // Small dismiss button (at least 36dp visual inside 48dp capsule height)
        val closeButton = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setColorFilter(Color.parseColor("#9AA5BA"))
            setPadding(dp(6), dp(6), dp(6), dp(6))
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
            contentDescription = "Hide floating overlay"
            setOnClickListener {
                serviceScope.launch {
                    settingsRepository.setOverlayEnabled(false)
                }
                removeOverlay()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }

        container.addView(dot)
        container.addView(statusLabel)
        container.addView(actionIcon)
        container.addView(closeButton)

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(180)
        }

        // Smooth drag-to-move with edge snap + tap-to-toggle
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        container.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > dp(6) || abs(dy) > dp(6)) {
                        moved = true
                    }
                    params.x = initialX + dx
                    params.y = initialY + dy
                    overlayView?.let { windowManager.updateViewLayout(it, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        onOverlayPrimaryTap()
                    } else {
                        snapToNearestEdge(params, dp(14))
                    }
                    true
                }
                else -> false
            }
        }

        windowManager.addView(container, params)
        overlayView = container
        layoutParams = params
        CaptureRuntimeState.setOverlayRunning(true)
    }

    private fun snapToNearestEdge(params: WindowManager.LayoutParams, marginPx: Int) {
        val screenWidth = resources.displayMetrics.widthPixels
        val viewWidth = overlayView?.width ?: 0
        val center = params.x + viewWidth / 2
        val targetX = if (center < screenWidth / 2) {
            marginPx
        } else {
            (screenWidth - viewWidth - marginPx).coerceAtLeast(marginPx)
        }
        ValueAnimator.ofInt(params.x, targetX).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                params.x = anim.animatedValue as Int
                overlayView?.let { runCatching { windowManager.updateViewLayout(it, params) } }
            }
            start()
        }
    }

    private fun onOverlayPrimaryTap() {
        when (CaptureRuntimeState.captureState.value) {
            is CaptureState.Capturing -> AudioCaptureService.stopCapture(this)
            is CaptureState.Idle, is CaptureState.Error -> {
                serviceScope.launch {
                    val source = settingsRepository.settingsFlow.first().audioSource
                    val hasAudioPerm = ContextCompat.checkSelfPermission(
                        this@OverlayControlService,
                        android.Manifest.permission.RECORD_AUDIO
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    when {
                        !source.requiresMediaProjection && hasAudioPerm -> {
                            AudioCaptureService.startMicCapture(this@OverlayControlService)
                        }
                        source.requiresMediaProjection && hasAudioPerm && CaptureRuntimeState.isProjectionArmed.value -> {
                            AudioCaptureService.startArmedCapture(this@OverlayControlService)
                        }
                        else -> {
                            CapturePromptActivity.launch(this@OverlayControlService)
                        }
                    }
                }
            }
            is CaptureState.Finalizing -> Unit
        }
    }

    private fun observeCaptureState() {
        serviceScope.launch {
            CaptureRuntimeState.captureState.collect { state ->
                updateOverlayVisuals(state)
            }
        }
    }

    private fun updateOverlayVisuals(state: CaptureState) {
        val label = labelView ?: return
        val dot = dotView ?: return
        val icon = actionIconView ?: return
        val bg = pillBg ?: return
        val density = resources.displayMetrics.density

        when (state) {
            is CaptureState.Capturing -> {
                label.text = Formatters.formatDuration(state.elapsedMs)
                icon.setImageResource(android.R.drawable.ic_media_pause)
                icon.setColorFilter(Color.parseColor("#FFFFFF"))
                bg.setColor(Color.parseColor("#F0B91C1C"))
                bg.setStroke((1.5f * density).toInt(), Color.parseColor("#FFFF8A80"))
                (dot.background as? GradientDrawable)?.setColor(Color.parseColor("#FFFFFF"))
                if (pulseAnimator == null) {
                    pulseAnimator = ObjectAnimator.ofFloat(dot, View.ALPHA, 1f, 0.25f).apply {
                        duration = 650L
                        repeatMode = ValueAnimator.REVERSE
                        repeatCount = ValueAnimator.INFINITE
                        start()
                    }
                }
            }
            is CaptureState.Finalizing -> {
                pulseAnimator?.cancel()
                pulseAnimator = null
                dot.alpha = 1f
                label.text = "SAVING"
                bg.setColor(Color.parseColor("#EA1A2130"))
                bg.setStroke((1 * density).toInt(), Color.parseColor("#FF2EE6A6"))
                (dot.background as? GradientDrawable)?.setColor(Color.parseColor("#2EE6A6"))
            }
            is CaptureState.Idle, is CaptureState.Error -> {
                pulseAnimator?.cancel()
                pulseAnimator = null
                dot.alpha = 1f
                label.text = "REC"
                icon.setImageResource(android.R.drawable.ic_btn_speak_now)
                icon.setColorFilter(Color.parseColor("#FF5A4E"))
                bg.setColor(Color.parseColor("#EA131822"))
                bg.setStroke((1 * density).toInt(), Color.parseColor("#66FF5A4E"))
                (dot.background as? GradientDrawable)?.setColor(Color.parseColor("#FF5A4E"))
            }
        }
    }

    private fun removeOverlay() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        overlayView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        overlayView = null
        layoutParams = null
        CaptureRuntimeState.setOverlayRunning(false)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_overlay),
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "Keeps the floating quick-record overlay active over other apps"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildOverlayNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val hideIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, OverlayControlService::class.java).apply { action = ACTION_HIDE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_overlay_title))
            .setContentText("Tap the floating pill over any app to record or stop.")
            .setSmallIcon(R.drawable.ic_stat_wavecap)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.action_close),
                hideIntent
            )
            .build()
    }

    override fun onDestroy() {
        removeOverlay()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
