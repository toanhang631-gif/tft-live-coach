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

/**
 * Bộ não Multimodal Vision AI (Gemini Flash):
 * Gửi ảnh chụp màn hình TFT thực tế + context OCR + meta Set 19 lên Gemini
 * để nhận lệnh shot-call cụ thể: mua ai, bán ai, ghép đồ gì, lên sân ai, đi chợ nhặt gì.
 */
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
        apiKey: String,
        model: String
    ): VisionCoachResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext VisionCoachResult(
                spokenText = "Chưa có Gemini API Key. Mở app để dán key trước khi soi.",
                isError = true
            )
        }

        val base64Jpeg = encodeResizedJpeg(frame, maxWidth = 1280, quality = 80)
        val prompt = buildPrompt(state)

        val requestJson = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(
                        JSONObject().put(
                            "text",
                            "Bạn là tuyển thủ TFT Top 1 thế giới đang ngồi cạnh shot-call trực tiếp bằng giọng nói tiếng Việt. " +
                                "CHỈ đọc lệnh hành động cụ thể nhìn thấy trên màn hình (tối đa 45 từ, 2-3 câu cực ngắn để kịp thao tác). " +
                                "CẤM nói chung chung kiểu 'giữ máu tích tiền' nếu không nói rõ hành động. " +
                                "Nếu không nhìn rõ tướng/đồ nào thì nói thẳng là chưa thấy rõ (hoặc nhắc mở Shop), tuyệt đối không bịa tên tướng."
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
                    .put("temperature", 0.25)
                    .put("maxOutputTokens", 140)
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
                    VisionCoachResult("AI chưa trả về lệnh rõ ràng, thử bấm soi lại.", isError = true)
                } else {
                    VisionCoachResult(text.replace("*", "").replace("#", "").replace("\n", " ").trim())
                }
            }
        }.getOrElse { ex ->
            VisionCoachResult("Lỗi mạng khi gọi AI: ${ex.message?.take(40) ?: "unknown"}", isError = true)
        }
    }

    private fun buildPrompt(state: GameState?): String {
        val hudInfo = state?.shortHudSummary() ?: "chưa đọc được OCR"
        val traits = state?.traits?.joinToString(", ") { "${it.name} ${it.count}" } ?: "chưa rõ"
        return """
Phiên bản: ${metaKb.setLabel}.
OCR phụ trợ: $hudInfo. Tộc/hệ OCR: $traits.
Meta tham khảo: ${metaKb.summaryForPrompt()}.

Hãy nhìn kỹ ảnh chụp màn hình TFT Mobile này và ra lệnh NGAY theo đúng tình huống đang hiện:
- Nếu ĐANG MỞ SHOP: mua tướng nào, bỏ/bán tướng nào, cho ai lên sân.
- Nếu ĐANG Ở BÀN CỜ: có nên lên cấp không, ghép mảnh đồ nào lắp cho tướng nào (hoặc chuyển đồ nếu cần).
- Nếu ĐANG CHỌN LÕI: chọn lõi nào (trái/giữa/phải) và lý do 3 chữ.
- Nếu ĐANG ĐI CHỢ (carousel): ưu tiên nhặt mảnh trang bị nào cho form bài hiện tại.
Chỉ trả lời bằng 2-3 câu ngắn gọn, đọc thẳng thành lệnh tiếng Việt tự nhiên.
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
