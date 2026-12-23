package com.tftcoach.live

import android.graphics.Bitmap
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

data class VisionCoachResult(
    val spokenText: String,
    val isError: Boolean = false
)

class GeminiVisionCoach(private val metaKb: MetaKnowledgeBase) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun analyzeFrame(
        frame: Bitmap,
        state: GameState?,
        question: CoachQuestion,
        apiKey: String,
        model: String
    ): VisionCoachResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext VisionCoachResult(
                spokenText = "Chưa có Gemini API Key. Mở app để dán key trước khi hỏi.",
                isError = true
            )
        }

        val base64Jpeg = encodeResizedJpeg(frame, maxWidth = 1280, quality = 80)
        val prompt = buildPrompt(state, question)

        val requestJson = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(
                        JSONObject().put(
                            "text",
                            "Bạn là tuyển thủ TFT Top 1 thế giới đang ngồi cạnh shot-call trực tiếp bằng giọng nói tiếng Việt. " +
                                "Chỉ trả lời đúng câu hỏi người dùng chọn, tối đa 40 từ (1-2 câu cực ngắn, chốt thẳng hành động để kịp bấm tay). " +
                                "Không vòng vo, không nói chung chung 'giữ máu tích tiền'. Không nhìn rõ tướng/đồ thì nói thẳng chưa thấy rõ, tuyệt đối không bịa."
                        )
                    )
                )
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray()
                            .put(
                                JSONObject().put(
                                    "inline_data",
                                    JSONObject()
                                        .put("mime_type", "image/jpeg")
                                        .put("data", base64Jpeg)
                                )
                            )
                            .put(JSONObject().put("text", prompt))
                    )
                )
            )
            put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.2)
                    .put("maxOutputTokens", 130)
            )
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
        val request = Request.Builder()
            .url(url)
            .post(requestJson.toString().toRequestBody(jsonMedia))
            .build()

        runCatching {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errMsg = runCatching {
                        JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                    }.getOrDefault("")
                    return@withContext VisionCoachResult(
                        spokenText = "Lỗi API ${response.code}. ${errMsg.take(60)}".trim(),
                        isError = true
                    )
                }

                val json = JSONObject(body)
                val text = json.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    ?.trim()
                    .orEmpty()

                if (text.isBlank()) {
                    VisionCoachResult("AI chưa đọc rõ màn hình, thử hỏi lại.", isError = true)
                } else {
                    VisionCoachResult(text.replace("*", "").replace("#", "").replace("\n", " ").trim())
                }
            }
        }.getOrElse { ex ->
            VisionCoachResult("Lỗi mạng khi gọi AI: ${ex.message?.take(40) ?: "unknown"}", isError = true)
        }
    }

    private fun buildPrompt(state: GameState?, question: CoachQuestion): String {
        val hudInfo = state?.shortHudSummary() ?: "chưa đọc được OCR"
        val traits = state?.traits?.joinToString(", ") { "${it.name} ${it.count}" } ?: "chưa rõ"
        return """
Phiên bản: ${metaKb.setLabel}.
OCR phụ trợ: $hudInfo. Tộc/hệ OCR: $traits.
Meta tham khảo: ${metaKb.summaryForPrompt()}.

CÂU HỎI NGƯỜI CHƠI CHỌN: ${question.label}
YÊU CẦU: ${question.focusPrompt}
""".trimIndent()
    }

    private fun encodeResizedJpeg(source: Bitmap, maxWidth: Int, quality: Int): String {
        val scaled = if (source.width > maxWidth) {
            val ratio = maxWidth.toFloat() / source.width.toFloat()
            val newH = (source.height * ratio).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(source, maxWidth, newH, true)
        } else {
            source
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (scaled !== source) scaled.recycle()
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
}
