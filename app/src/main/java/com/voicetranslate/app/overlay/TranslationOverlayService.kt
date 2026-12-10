package com.voicetranslate.app.overlay

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.voicetranslate.app.core.AppContainer
import com.voicetranslate.app.core.AppSettings
import com.voicetranslate.app.core.AudioSourceMode
import com.voicetranslate.app.ui.MainActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class TranslationOverlayService : LifecycleService(), SavedStateRegistryOwner {

    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    private lateinit var windowManager: WindowManager
    private lateinit var container: AppContainer
    private var overlayView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isClickThroughLocked = false

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        container = AppContainer.get(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)

        when (intent?.action) {
            ACTION_STOP -> {
                container.pipeline.stopSession()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_UNLOCK -> {
                setOverlayLocked(false)
            }

            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val projectionData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_PROJECTION_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_PROJECTION_DATA)
                }

                val hasProjection = resultCode == Activity.RESULT_OK && projectionData != null
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    if (hasProjection) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    } else {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    }
                } else {
                    0
                }

                // Android 14+ requires startForeground before calling getMediaProjection()
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    buildNotification(locked = isClickThroughLocked),
                    fgsType
                )

                if (hasProjection && projectionData != null) {
                    val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    val projection = mpm.getMediaProjection(resultCode, projectionData)
                    container.pipeline.setMediaProjection(projection)
                } else {
                    container.pipeline.setMediaProjection(null)
                    container.pipeline.switchAudioSource(AudioSourceMode.MICROPHONE)
                }

                lifecycleScope.launch {
                    val initialSettings = container.settingsRepository.settingsFlow.first()
                    attachOverlayIfNeeded(initialSettings)
                    container.pipeline.startOverlaySession()
                }
            }
        }

        return START_STICKY
    }

    private fun dpToPx(dp: Int): Int =
        (dp * resources.displayMetrics.density).roundToInt()

    private fun pxToDp(px: Int): Int =
        (px / resources.displayMetrics.density).roundToInt()

    private fun attachOverlayIfNeeded(initialSettings: AppSettings) {
        if (overlayView != null) return

        val dm = resources.displayMetrics
        val minWidthPx = dpToPx(240)
        val maxWidthPx = (dm.widthPixels * 0.98f).roundToInt()
        val minHeightPx = dpToPx(130)
        val maxHeightPx = (dm.heightPixels * 0.78f).roundToInt()

        val initialWidth = dpToPx(initialSettings.overlayWidthDp).coerceIn(minWidthPx, maxWidthPx)
        val initialHeight = dpToPx(initialSettings.overlayHeightDp).coerceIn(minHeightPx, maxHeightPx)

        val params = WindowManager.LayoutParams(
            initialWidth,
            initialHeight,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = dpToPx(64)
        }

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@TranslationOverlayService)
            setViewTreeSavedStateRegistryOwner(this@TranslationOverlayService)
            setContent {
                val pipelineState by container.pipeline.state.collectAsState()
                val settings by container.settingsRepository.settingsFlow.collectAsState(
                    initial = initialSettings
                )
                OverlaySubtitleCard(
                    pipelineState = pipelineState,
                    settings = settings,
                    onDrag = { dx, dy ->
                        params.x += dx.roundToInt()
                        params.y += dy.roundToInt()
                        runCatching { windowManager.updateViewLayout(this, params) }
                    },
                    onResize = { dx, dy ->
                        params.width = (params.width + dx.roundToInt()).coerceIn(minWidthPx, maxWidthPx)
                        params.height = (params.height + dy.roundToInt()).coerceIn(minHeightPx, maxHeightPx)
                        runCatching { windowManager.updateViewLayout(this, params) }
                    },
                    onResizeEnd = {
                        val wDp = pxToDp(params.width)
                        val hDp = pxToDp(params.height)
                        lifecycleScope.launch {
                            container.settingsRepository.update {
                                it.copy(overlayWidthDp = wDp, overlayHeightDp = hDp)
                            }
                        }
                    },
                    onFontDelta = { delta ->
                        lifecycleScope.launch {
                            container.settingsRepository.update {
                                it.copy(overlayFontSizeSp = (it.overlayFontSizeSp + delta).coerceIn(13f, 26f))
                            }
                        }
                    },
                    onClear = { container.pipeline.clearSubtitles() },
                    onToggleLock = { setOverlayLocked(!isClickThroughLocked) },
                    onTogglePause = { container.pipeline.togglePause() },
                    onSwitchAudioSource = {
                        val next = if (settings.audioSource == AudioSourceMode.INTERNAL_AUDIO) {
                            AudioSourceMode.MICROPHONE
                        } else {
                            AudioSourceMode.INTERNAL_AUDIO
                        }
                        container.pipeline.switchAudioSource(next)
                    },
                    onSwitchToMic = {
                        container.pipeline.switchAudioSource(AudioSourceMode.MICROPHONE)
                    },
                    onCycleStt = { container.pipeline.cycleSttEngine() },
                    onCycleTranslation = { container.pipeline.cycleTranslationEngine() },
                    onClose = {
                        container.pipeline.stopSession()
                        stopSelf()
                    }
                )
            }
        }

        layoutParams = params
        overlayView = view
        windowManager.addView(view, params)
    }

    private fun setOverlayLocked(locked: Boolean) {
        isClickThroughLocked = locked
        container.pipeline.setLocked(locked)
        val params = layoutParams
        val view = overlayView
        if (params != null && view != null) {
            params.flags = if (locked) {
                params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            } else {
                params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            }
            runCatching { windowManager.updateViewLayout(view, params) }
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(locked))
    }

    override fun onDestroy() {
        overlayView?.let { runCatching { windowManager.removeView(it) } }
        overlayView = null
        layoutParams = null
        isClickThroughLocked = false
        container.pipeline.stopSession()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Live Voice Translation",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Active floating subtitle translation overlay"
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(locked: Boolean): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, TranslationOverlayService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(
                if (locked) "VoiceTranslate Overlay (Locked)" else "VoiceTranslate Overlay Active"
            )
            .setContentText(
                if (locked) {
                    "Click-through lock enabled — tap Unlock to interact with overlay"
                } else {
                    "Translating live audio into floating subtitles"
                }
            )
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(openPending)

        if (locked) {
            val unlockIntent = Intent(this, TranslationOverlayService::class.java).apply {
                action = ACTION_UNLOCK
            }
            val unlockPending = PendingIntent.getService(
                this,
                2,
                unlockIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(android.R.drawable.ic_lock_idle_lock, "Unlock", unlockPending)
        }

        return builder
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPending)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "voice_translate_overlay"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.voicetranslate.app.ACTION_START"
        const val ACTION_STOP = "com.voicetranslate.app.ACTION_STOP"
        const val ACTION_UNLOCK = "com.voicetranslate.app.ACTION_UNLOCK"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_PROJECTION_DATA = "extra_projection_data"

        fun createStartIntent(
            context: Context,
            resultCode: Int = Activity.RESULT_CANCELED,
            projectionData: Intent? = null
        ): Intent = Intent(context, TranslationOverlayService::class.java).apply {
            action = ACTION_START
            putExtra(EXTRA_RESULT_CODE, resultCode)
            if (projectionData != null) {
                putExtra(EXTRA_PROJECTION_DATA, projectionData)
            }
        }

        fun createStopIntent(context: Context): Intent =
            Intent(context, TranslationOverlayService::class.java).apply {
                action = ACTION_STOP
            }

        fun createUnlockIntent(context: Context): Intent =
            Intent(context, TranslationOverlayService::class.java).apply {
                action = ACTION_UNLOCK
            }
    }
}
