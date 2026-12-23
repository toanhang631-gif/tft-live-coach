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
    private val onInspectNow: () -> Unit,
    private val onToggleAuto: () -> Boolean,
    private val onStopRequested: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var rootView: LinearLayout? = null
    private var statusText: TextView? = null
    private var soiBtn: TextView? = null
    private var autoBtn: TextView? = null

    @SuppressLint("ClickableViewAccessibility")
    fun show(initialAuto: Boolean) {
        if (!Settings.canDrawOverlays(context) || rootView != null) return

        val bg = GradientDrawable().apply {
            setColor(Color.parseColor("#D9111827"))
            cornerRadius = 28f
            setStroke(2, Color.parseColor("#88FFD166"))
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = bg
            setPadding(18, 10, 14, 10)
        }

        val btnSoi = TextView(context).apply {
            text = "SOI"
            setTextColor(Color.parseColor("#111827"))
            textSize = 11f
            setPadding(14, 6, 14, 6)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FBBF24"))
                cornerRadius = 18f
            }
            setOnClickListener { onInspectNow() }
        }

        val tvStatus = TextView(context).apply {
            text = "-- | L? | ?g"
            setTextColor(Color.WHITE)
            textSize = 11f
            setPadding(12, 0, 12, 0)
            setOnClickListener { onInspectNow() }
        }

        val btnAuto = TextView(context).apply {
            text = if (initialAuto) "AUTO" else "TAY"
            setTextColor(if (initialAuto) Color.parseColor("#4ADE80") else Color.parseColor("#94A3B8"))
            textSize = 11f
            setPadding(8, 4, 8, 4)
            setOnClickListener {
                val enabled = onToggleAuto()
                text = if (enabled) "AUTO" else "TAY"
                setTextColor(if (enabled) Color.parseColor("#4ADE80") else Color.parseColor("#94A3B8"))
            }
        }

        val btnClose = TextView(context).apply {
            text = "✕"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            setPadding(10, 4, 4, 4)
            setOnClickListener { onStopRequested() }
        }

        container.addView(btnSoi)
        container.addView(tvStatus)
        container.addView(btnAuto)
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
                    if (abs(dx) > 10 || abs(dy) > 10) {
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

        soiBtn = btnSoi
        statusText = tvStatus
        autoBtn = btnAuto
        rootView = container
        windowManager.addView(container, params)
    }

    fun updateHud(text: String) {
        statusText?.post { statusText?.text = text }
    }

    fun setAnalyzing(isBusy: Boolean) {
        soiBtn?.post {
            soiBtn?.text = if (isBusy) "..." else "SOI"
        }
    }

    fun hide() {
        rootView?.let { runCatching { windowManager.removeView(it) } }
        rootView = null
        statusText = null
        soiBtn = null
        autoBtn = null
    }
}
