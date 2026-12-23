package com.tftcoach.live

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

class FloatingOverlayController(
    private val context: Context,
    private val onTogglePause: () -> Boolean,
    private val onForceCall: () -> Unit,
    private val onStopRequested: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var rootView: LinearLayout? = null
    private var statusText: TextView? = null
    private var toggleBtn: TextView? = null

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (!Settings.canDrawOverlays(context) || rootView != null) return

        val bg = GradientDrawable().apply {
            setColor(Color.parseColor("#CC1A1A2E"))
            cornerRadius = 28f
            setStroke(2, Color.parseColor("#66FFD166"))
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = bg
            setPadding(22, 10, 18, 10)
        }

        val tvStatus = TextView(context).apply {
            text = "TFT • --"
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(0, 0, 16, 0)
            setOnClickListener { onForceCall() }
        }

        val btnPause = TextView(context).apply {
            text = "ON"
            setTextColor(Color.parseColor("#4ADE80"))
            textSize = 12f
            setPadding(12, 4, 12, 4)
            setOnClickListener {
                val paused = onTogglePause()
                text = if (paused) "OFF" else "ON"
                setTextColor(if (paused) Color.parseColor("#F87171") else Color.parseColor("#4ADE80"))
            }
        }

        val btnClose = TextView(context).apply {
            text = "✕"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            setPadding(12, 4, 4, 4)
            setOnClickListener { onStopRequested() }
        }

        container.addView(tvStatus)
        container.addView(btnPause)
        container.addView(btnClose)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 140
        }

        // Cho phép kéo thả bong bóng sang góc bất kỳ trên màn hình game
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        container.setOnTouchListener { _: View, event: MotionEvent ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) {
                        moved = true
                        params.x = initialX + dx
                        params.y = initialY + dy
                        runCatching { windowManager.updateViewLayout(container, params) }
                    }
                    moved
                }
                else -> false
            }
        }

        statusText = tvStatus
        toggleBtn = btnPause
        rootView = container
        windowManager.addView(container, params)
    }

    fun updateHud(text: String) {
        statusText?.post { statusText?.text = text }
    }

    fun hide() {
        rootView?.let { runCatching { windowManager.removeView(it) } }
        rootView = null
        statusText = null
        toggleBtn = null
    }
}
