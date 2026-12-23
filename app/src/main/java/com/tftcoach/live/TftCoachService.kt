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
import java.util.concurrent.atomic.AtomicBoolean

class TftCoachService : Service() {

    companion object {
        const val ACTION_START = "com.tftcoach.live.ACTION_START"
        const val ACTION_STOP = "com.tftcoach.live.ACTION_STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"

        const val BROADCAST_STATE_UPDATE = "com.tftcoach.live.STATE_UPDATE"
        const val EXTRA_DEBUG_TEXT = "debug_text"
        const val EXTRA_ADVICE_TEXT = "advice_text"

        private const val CHANNEL_ID = "tft_live_coach_channel"
        private const val NOTIFICATION_ID = 1001
        private const val CAPTURE_INTERVAL_MS = 1600L
        private const val AUTO_VISION_COOLDOWN_MS = 12_000L
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null

    private var lastState: GameState? = null
    private var lastAutoStage: String? = null
    private var lastVisionCallMs: Long = 0L
    private var autoStageEnabled: Boolean = false
    private val isAnalyzing = AtomicBoolean(false)

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var captureJob: Job? = null

    private lateinit var metaKb: MetaKnowledgeBase
    private lateinit var parser: GameStateParser
    private lateinit var visionCoach: GeminiVisionCoach
    private lateinit var voiceCoach: VoiceCoach
    private lateinit var overlayController: FloatingOverlayController

    override fun onCreate() {
        super.onCreate()
        RoiConfig.load(this)
        metaKb = MetaKnowledgeBase(this)
        parser = GameStateParser()
        visionCoach = GeminiVisionCoach(metaKb)
        voiceCoach = VoiceCoach(this)
        autoStageEnabled = CoachPrefs.isAutoStageEnabled(this)

        overlayController = FloatingOverlayController(
            context = this,
            onQuestionSelected = { question -> triggerVisionAnalysis(question, waitForMenuHide = true) },
            onToggleAuto = {
                autoStageEnabled = !autoStageEnabled
                voiceCoach.speak(if (autoStageEnabled) "Bật tự soi mỗi round" else "Chế độ bấm tay", flushQueue = true)
                autoStageEnabled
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
                autoStageEnabled = CoachPrefs.isAutoStageEnabled(this)
                voiceCoach.setSpeechRate(CoachPrefs.getSpeechRate(this))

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
                    val shown = overlayController.show(autoStageEnabled)
                    if (!shown) {
                        voiceCoach.speak("Chưa có quyền hiển thị nổi. Vào cài đặt ứng dụng bật hiển thị trên ứng dụng khác.", flushQueue = true)
                    } else if (CoachPrefs.getApiKey(this).isBlank()) {
                        voiceCoach.speak("Đã bật menu hỏi AI, nhưng bạn chưa dán Gemini API Key.", flushQueue = true)
                    } else {
                        voiceCoach.speak("Đã bật cố vấn. Chạm nút Hỏi AI để chọn câu hỏi.", flushQueue = true)
                    }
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
                val bitmap = acquireLatestBitmap()
                if (bitmap != null) {
                    try {
                        val state = parser.parse(bitmap)
                        lastState = state
                        overlayController.updateHud(state.shortHudSummary())
                        broadcastUpdate(debugText = state.debugText(), adviceText = null)

                        val stage = state.stage
                        val now = System.currentTimeMillis()
                        if (autoStageEnabled &&
                            stage != null &&
                            stage != lastAutoStage &&
                            now - lastVisionCallMs >= AUTO_VISION_COOLDOWN_MS &&
                            CoachPrefs.getApiKey(this@TftCoachService).isNotBlank()
                        ) {
                            lastAutoStage = stage
                            val snapshot = bitmap.copy(Bitmap.Config.ARGB_8888, false)
                            runVisionOnSnapshot(snapshot, state, CoachQuestion.FULL_SCAN)
                        }
                    } finally {
                        bitmap.recycle()
                    }
                }
                delay(CAPTURE_INTERVAL_MS)
            }
        }
    }

    private fun triggerVisionAnalysis(question: CoachQuestion, waitForMenuHide: Boolean) {
        if (isAnalyzing.get()) return
        serviceScope.launch {
            if (waitForMenuHide) {
                // Chờ 180ms để menu nổi ẩn hẳn rồi mới chụp màn hình game sạch
                delay(180L)
            }
            val freshBitmap = acquireLatestBitmap()
            if (freshBitmap == null) {
                voiceCoach.speak("Chưa chụp được màn hình, thử lại sau một giây.", flushQueue = true)
                return@launch
            }
            runVisionOnSnapshot(freshBitmap, lastState, question)
        }
    }

    private fun runVisionOnSnapshot(snapshot: Bitmap, state: GameState?, question: CoachQuestion) {
        if (!isAnalyzing.compareAndSet(false, true)) {
            snapshot.recycle()
            return
        }
        lastVisionCallMs = System.currentTimeMillis()
        overlayController.setAnalyzing(true)

        val apiKey = CoachPrefs.getApiKey(this)
        val model = CoachPrefs.getModel(this)

        serviceScope.launch {
            try {
                val result = visionCoach.analyzeFrame(snapshot, state, question, apiKey, model)
                broadcastUpdate(
                    debugText = state?.debugText(),
                    adviceText = "[${question.label}] ${result.spokenText}"
                )
                voiceCoach.speak(result.spokenText, flushQueue = true)
            } finally {
                snapshot.recycle()
                isAnalyzing.set(false)
                overlayController.setAnalyzing(false)
            }
        }
    }

    private fun broadcastUpdate(debugText: String?, adviceText: String?) {
        val intent = Intent(BROADCAST_STATE_UPDATE).setPackage(packageName)
        if (debugText != null) intent.putExtra(EXTRA_DEBUG_TEXT, debugText)
        if (adviceText != null) intent.putExtra(EXTRA_ADVICE_TEXT, adviceText)
        sendBroadcast(intent)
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
            .setContentTitle("TFT Live Vision Coach")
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
