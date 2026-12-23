package com.tftcoach.live

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

/**
 * Màn hình kiểm tra & căn chỉnh trực quan các khung cắt ROI trên chính ảnh screenshot TFT của bạn.
 * Mọi thay đổi được lưu vào SharedPreferences và áp dụng ngay không cần build lại app.
 */
class RoiCalibrationActivity : AppCompatActivity() {

    private lateinit var previewView: ImageView
    private lateinit var keySpinner: Spinner
    private lateinit var txtCoords: TextView
    private var sourceBitmap: Bitmap? = null
    private var selectedKey: RoiKey = RoiKey.STAGE

    private val pickImageLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                contentResolver.openInputStream(uri)?.use { stream ->
                    sourceBitmap?.recycle()
                    sourceBitmap = BitmapFactory.decodeStream(stream)
                    renderOverlay()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RoiConfig.load(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#111827"))
            setPadding(16, 16, 16, 16)
        }

        previewView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 2.2f)
        }

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            setPadding(16, 0, 0, 0)
            gravity = Gravity.TOP
        }

        val btnPick = Button(this).apply {
            text = "Chọn ảnh TFT"
            setOnClickListener { pickImageLauncher.launch("image/*") }
        }

        keySpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@RoiCalibrationActivity,
                android.R.layout.simple_spinner_dropdown_item,
                RoiKey.entries.map { it.label }
            )
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                    selectedKey = RoiKey.entries[pos]
                    updateCoordsLabel()
                    renderOverlay()
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }

        txtCoords = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 11f
            setPadding(0, 8, 0, 8)
        }

        val btnNudgeLeft = makeMiniRow("Dịch X (-/+)") { delta ->
            val r = RoiConfig.get(selectedKey)
            val w = r.right - r.left
            val nl = (r.left + delta).coerceIn(0f, 1f - w)
            RoiConfig.save(this, selectedKey, NormalizedRect(nl, r.top, nl + w, r.bottom))
            renderOverlay()
        }

        val btnNudgeY = makeMiniRow("Dịch Y (-/+)") { delta ->
            val r = RoiConfig.get(selectedKey)
            val h = r.bottom - r.top
            val nt = (r.top + delta).coerceIn(0f, 1f - h)
            RoiConfig.save(this, selectedKey, NormalizedRect(r.left, nt, r.right, nt + h))
            renderOverlay()
        }

        val btnReset = Button(this).apply {
            text = "Khôi phục mặc định"
            setOnClickListener {
                RoiConfig.resetAll(this@RoiCalibrationActivity)
                renderOverlay()
            }
        }

        controls.addView(btnPick)
        controls.addView(keySpinner)
        controls.addView(txtCoords)
        controls.addView(btnNudgeLeft)
        controls.addView(btnNudgeY)
        controls.addView(btnReset)

        root.addView(previewView)
        root.addView(controls)
        setContentView(root)
        updateCoordsLabel()
    }

    private fun makeMiniRow(label: String, onStep: (Float) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 6, 0, 6)
        }
        val tv = TextView(this).apply {
            text = label
            setTextColor(Color.LTGRAY)
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val minus = Button(this).apply {
            text = "-"
            setOnClickListener { onStep(-0.01f) }
        }
        val plus = Button(this).apply {
            text = "+"
            setOnClickListener { onStep(0.01f) }
        }
        row.addView(tv)
        row.addView(minus)
        row.addView(plus)
        return row
    }

    private fun updateCoordsLabel() {
        val r = RoiConfig.get(selectedKey)
        txtCoords.text = "${selectedKey.label}: L=%.2f T=%.2f R=%.2f B=%.2f"
            .format(r.left, r.top, r.right, r.bottom)
    }

    private fun renderOverlay() {
        updateCoordsLabel()
        val src = sourceBitmap ?: return
        val mutable = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(mutable)

        val paint = Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = (mutable.width * 0.004f).coerceAtLeast(3f)
        }
        val labelPaint = Paint().apply {
            textSize = (mutable.height * 0.032f).coerceAtLeast(22f)
            isFakeBoldText = true
        }

        RoiKey.entries.forEach { key ->
            val rect = RoiConfig.get(key).toPixelRect(mutable.width, mutable.height)
            val isSelected = key == selectedKey
            paint.color = if (isSelected) Color.YELLOW else Color.CYAN
            labelPaint.color = paint.color
            canvas.drawRect(rect, paint)
            canvas.drawText(key.label, rect.left.toFloat(), (rect.top - 6f).coerceAtLeast(24f), labelPaint)
        }

        previewView.setImageBitmap(mutable)
    }

    override fun onDestroy() {
        sourceBitmap?.recycle()
        super.onDestroy()
    }
}
