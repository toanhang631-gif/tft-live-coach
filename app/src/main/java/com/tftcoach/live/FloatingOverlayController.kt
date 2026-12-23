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
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs

class FloatingOverlayController(
    private val context: Context,
    private val onQuestionSelected: (CoachQuestion) -> Unit,
    private val onToggleAuto: () -> Boolean,
    private val onStopRequested: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var rootView: LinearLayout? = null
    private var menuScrollView: ScrollView? = null
    private var statusText: TextView? = null
    private var menuBtn: TextView? = null
    private var isMenuOpen = false

    @SuppressLint("ClickableViewAccessibility")
    fun show(initialAuto: Boolean): Boolean {
        if (!Settings.canDrawOverlays(context)) return false
        if (rootView != null) return true

        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START
        }

        // Thanh pill thu gọn (luôn nổi)
        val pillBg = GradientDrawable().apply {
            setColor(Color.parseColor("#E6111827"))
            cornerRadius = 32f
            setStroke(2, Color.parseColor("#BBFBBF24"))
        }

        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pillBg
            setPadding(16, 10, 14, 10)
        }

        val btnMenu = TextView(context).apply {
            text = "HỎI AI"
            setTextColor(Color.parseColor("#111827"))
            textSize = 11f
            setPadding(16, 6, 16, 6)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FBBF24"))
                cornerRadius = 20f
            }
            setOnClickListener { toggleMenu() }
        }

        val tvStatus = TextView(context).apply {
            text = "-- | L? | ?g"
            setTextColor(Color.WHITE)
            textSize = 11f
            setPadding(12, 0, 10, 0)
            setOnClickListener { toggleMenu() }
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
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 12f
            setPadding(10, 4, 4, 4)
            setOnClickListener { onStopRequested() }
        }

        pill.addView(btnMenu)
        pill.addView(tvStatus)
        pill.addView(btnAuto)
        pill.addView(btnClose)

        // Menu danh sách câu hỏi (ẩn mặc định, bấm HỎI AI mới xổ xuống)
        val menuBg = GradientDrawable().apply {
            setColor(Color.parseColor("#EE0F172A"))
            cornerRadius = 24f
            setStroke(2, Color.parseColor("#66FBBF24"))
        }

        val menuList = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = menuBg
            setPadding(12, 10, 12, 10)
        }

        CoachQuestion.entries.forEach { q ->
            val item = TextView(context).apply {
                text = q.label
                setTextColor(Color.WHITE)
                textSize = 12f
                setPadding(18, 12, 22, 12)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#331E293B"))
                    cornerRadius = 14f
                }
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = 6
                }
                layoutParams = lp
                setOnClickListener {
                    // Đóng menu ngay trước khi chụp màn hình để menu không che mất tướng/đồ
                    collapseMenu()
                    onQuestionSelected(q)
                }
            }
            menuList.addView(item)
        }

        val scroll = ScrollView(context).apply {
            visibility = View.GONE
            addView(menuList)
        }
        val scrollLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            (context.resources.displayMetrics.heightPixels * 0.58f).toInt().coerceAtLeast(220)
        ).apply {
            topMargin = 8
        }

        wrapper.addView(pill)
        wrapper.addView(scroll, scrollLp)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 180
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        pill.setOnTouchListener { _: View, event: MotionEvent ->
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
                        runCatching { windowManager.updateViewLayout(wrapper, params) }
                    }
                    moved
                }
                else -> false
            }
        }

        menuBtn = btnMenu
        statusText = tvStatus
        menuScrollView = scroll
        rootView = wrapper
        windowManager.addView(wrapper, params)
        return true
    }

    private fun toggleMenu() {
        isMenuOpen = !isMenuOpen
        menuScrollView?.post {
            menuScrollView?.visibility = if (isMenuOpen) View.VISIBLE else View.GONE
        }
    }

    fun collapseMenu() {
        isMenuOpen = false
        menuScrollView?.post {
            menuScrollView?.visibility = View.GONE
        }
    }

    fun updateHud(text: String) {
        statusText?.post { statusText?.text = text }
    }

    fun setAnalyzing(isBusy: Boolean) {
        menuBtn?.post {
            menuBtn?.text = if (isBusy) "..." else "HỎI AI"
        }
    }

    fun hide() {
        rootView?.let { runCatching { windowManager.removeView(it) } }
        rootView = null
        menuScrollView = null
        statusText = null
        menuBtn = null
        isMenuOpen = false
    }
}
