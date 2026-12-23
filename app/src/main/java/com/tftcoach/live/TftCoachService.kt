package com.tftcoach.live

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class TftCoachService : Service() {

    companion object {
        const val ACTION_START = "com.tftcoach.live.ACTION_START"
        const val ACTION_STOP = "com.tftcoach.live.ACTION_STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_SPEECH_RATE = "speech_rate"

        const val BROADCAST_STATE_UPDATE = "com.tftcoach.live.STATE_UPDATE"
        const val EXTRA_DEBUG_TEXT = "debug_text"

        private const val CHANNEL_ID = "tft_live_coach_channel"
        private const val NOTIFICATION_ID = 1001
        private const val CAPTURE_INTERVAL_MS = 1400L
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null

    private var isPaused = false
    private var lastState: GameState? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var captureJob: Job? = null

    private lateinit var parser: GameStateParser
    private lateinit var decisionEngine: DecisionEngine
    private lateinit var voiceCoach: VoiceCoach
    private lateinit var overlayController: FloatingOverlayController

    override fun onCreate() {
        super.onCreate()
        RoiConfig.load(this)
        parser = GameStateParser()
        decisionEngine = DecisionEngine(MetaKnowledgeBase(this))
        voiceCoach = VoiceCoach(this)
        overlayController = FloatingOverlayController(
            context = this,
            onTogglePause = {
                isPaused = !isPaused
                voiceCoach.speak(if (isPaused) "Tạm dừng" else "Tiếp tục", flushQueue = true)
                isPaused
            },
            onForceCall = {
                val state = lastState
                if (state != null) {
                    voiceCoach.speak(decisionEngine.forceCall(state), flushQueue = true)
                } else {
                    voiceCoach.speak("Chưa đọc được bàn cờ, thử lại sau một giây.", flushQueue = true)
                }
            },
            onStopRequested = { stopSelf() }
        )
        createNotificationChannel()
        backgroundThread = HandlerThread("TftCaptureThread").apply { start() }
        backgroundHandler = Handler(backgroundThread!!.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val rate = intent.getFloatExtra(EXTRA_SPEECH_RATE, 1.20f)
                voiceCoach.setSpeechRate(rate)

                val notification = buildNotification("Đang theo dõi màn hình TFT...")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }

                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                if (resultCode == Activity.RESULT_OK && data != null) {
                    startProjection(resultCode, data)
                    overlayController.show()
                    voiceCoach.speak("Đã bật cố vấn TFT. Chúc bạn top một.", flushQueue = true)
                } else {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startProjection(resultCode: Int, data: Intent) {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = mpm.getMediaProjection(resultCode, data)

        mediaProjection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                super.onStop()
                stopSelf()
            }
        }, backgroundHandler)

        val metrics = resources.displayMetrics
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val density = metrics.densityDpi

        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "TftCoachDisplay",
            width,
            height,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface,
            null,
            backgroundHandler
        )

        startCaptureLoop()
    }

    private fun startCaptureLoop() {
        captureJob?.cancel()
        captureJob = serviceScope.launch {
            while (isActive) {
                if (!isPaused) {
                    val bitmap = acquireLatestBitmap()
                    if (bitmap != null) {
                        try {
                            val state = parser.parse(bitmap)
                            lastState = state
                            overlayController.updateHud(state.shortHudSummary())
                            sendBroadcast(
                                Intent(BROADCAST_STATE_UPDATE)
                                    .setPackage(packageName)
                                    .putExtra(EXTRA_DEBUG_TEXT, state.debugText())
                            )

                            val call = decisionEngine.evaluate(state)
                            if (call != null) {
                                voiceCoach.speak(call, flushQueue = true)
                            }
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
                delay(CAPTURE_INTERVAL_MS)
            }
        }
    }

    private fun acquireLatestBitmap(): Bitmap? {
        val reader = imageReader ?: return null
        val image = reader.acquireLatestImage() ?: return null
        return try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * image.width

            val raw = Bitmap.createBitmap(
                image.width + rowPadding / pixelStride,
                image.height,
                Bitmap.Config.ARGB_8888
            )
            raw.copyPixelsFromBuffer(buffer)
            if (rowPadding == 0) {
                raw
            } else {
                val cropped = Bitmap.createBitmap(raw, 0, 0, image.width, image.height)
                raw.recycle()
                cropped
            }
        } catch (_: Exception) {
            null
        } finally {
            image.close()
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "TFT Live Coach",
            NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("TFT Live Voice Coach")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        captureJob?.cancel()
        serviceScope.cancel()
        overlayController.hide()
        virtualDisplay?.release()
        imageReader?.close()
        mediaProjection?.stop()
        backgroundThread?.quitSafely()
        parser.close()
        voiceCoach.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
