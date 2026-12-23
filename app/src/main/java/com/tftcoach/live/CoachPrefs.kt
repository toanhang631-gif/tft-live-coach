package com.tftcoach.live

import android.content.Context

object CoachPrefs {
    private const val PREFS = "tft_coach_settings"
    private const val KEY_API_KEY = "gemini_api_key"
    private const val KEY_MODEL = "gemini_model"
    private const val KEY_AUTO_STAGE = "auto_stage_vision"
    private const val KEY_SPEECH_RATE = "speech_rate"

    const val DEFAULT_MODEL = "gemini-2.5-flash"

    fun getApiKey(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_API_KEY, "")?.trim().orEmpty()

    fun getModel(context: Context): String {
        val m = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_MODEL, DEFAULT_MODEL)?.trim()
        return if (m.isNullOrEmpty()) DEFAULT_MODEL else m
    }

    fun isAutoStageEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_STAGE, true)

    fun getSpeechRate(context: Context): Float =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getFloat(KEY_SPEECH_RATE, 1.20f)

    fun save(
        context: Context,
        apiKey: String,
        model: String,
        autoStage: Boolean,
        speechRate: Float
    ) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_API_KEY, apiKey.trim())
            .putString(KEY_MODEL, model.trim().ifEmpty { DEFAULT_MODEL })
            .putBoolean(KEY_AUTO_STAGE, autoStage)
            .putFloat(KEY_SPEECH_RATE, speechRate)
            .apply()
    }
}
