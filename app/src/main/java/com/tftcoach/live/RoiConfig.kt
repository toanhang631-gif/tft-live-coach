package com.tftcoach.live

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect

data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    fun toPixelRect(width: Int, height: Int): Rect {
        val l = (left * width).toInt().coerceIn(0, width - 1)
        val t = (top * height).toInt().coerceIn(0, height - 1)
        val r = (right * width).toInt().coerceIn(l + 1, width)
        val b = (bottom * height).toInt().coerceIn(t + 1, height)
        return Rect(l, t, r, b)
    }

    fun cropFrom(source: Bitmap): Bitmap {
        val rect = toPixelRect(source.width, source.height)
        return Bitmap.createBitmap(
            source,
            rect.left,
            rect.top,
            rect.width(),
            rect.height()
        )
    }

    fun serialize(): String = "$left,$top,$right,$bottom"

    companion object {
        fun deserialize(raw: String?): NormalizedRect? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split(",")
            if (parts.size != 4) return null
            return runCatching {
                NormalizedRect(
                    parts[0].toFloat().coerceIn(0f, 0.99f),
                    parts[1].toFloat().coerceIn(0f, 0.99f),
                    parts[2].toFloat().coerceIn(0.01f, 1f),
                    parts[3].toFloat().coerceIn(0.01f, 1f)
                )
            }.getOrNull()
        }
    }
}

enum class RoiKey(val label: String, val defaultRect: NormalizedRect) {
    STAGE("Stage", NormalizedRect(0.34f, 0.005f, 0.43f, 0.065f)),
    ROUND_TIMER("Timer", NormalizedRect(0.54f, 0.005f, 0.62f, 0.065f)),
    GOLD("Gold", NormalizedRect(0.89f, 0.82f, 0.99f, 0.93f)),
    LEVEL("XP/Level", NormalizedRect(0.03f, 0.75f, 0.13f, 0.83f)),
    TRAITS_PANEL("Traits", NormalizedRect(0.00f, 0.18f, 0.14f, 0.72f)),
    PLAYER_HP("Lobby HP", NormalizedRect(0.82f, 0.10f, 0.99f, 0.72f)),
    SHOP_BAR("Shop", NormalizedRect(0.13f, 0.76f, 0.87f, 0.99f))
}

object RoiConfig {
    private const val PREFS_NAME = "tft_coach_roi_prefs"

    // Mặc định đã căn theo bố cục TFT Mobile (client VN, màn ngang)
    private val activeRects = mutableMapOf<RoiKey, NormalizedRect>().apply {
        RoiKey.entries.forEach { put(it, it.defaultRect) }
    }

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        RoiKey.entries.forEach { key ->
            val saved = NormalizedRect.deserialize(prefs.getString(key.name, null))
            activeRects[key] = saved ?: key.defaultRect
        }
    }

    fun save(context: Context, key: RoiKey, rect: NormalizedRect) {
        activeRects[key] = rect
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(key.name, rect.serialize())
            .apply()
    }

    fun resetAll(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
        RoiKey.entries.forEach { activeRects[it] = it.defaultRect }
    }

    fun get(key: RoiKey): NormalizedRect = activeRects[key] ?: key.defaultRect
}
