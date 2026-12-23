package com.tftcoach.live

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class XpProgress(
    val current: Int,
    val needed: Int,
    val inferredLevel: Int?
)

data class TraitState(
    val name: String,
    val count: Int,
    val rawLine: String
)

data class GameState(
    val stage: String?,
    val timerSeconds: Int?,
    val gold: Int?,
    val xp: XpProgress?,
    val level: Int?,
    val traits: List<TraitState>,
    val lobbyHps: List<Int>,
    val rawStageText: String,
    val rawGoldText: String,
    val rawLevelText: String,
    val rawTraitsText: String,
    val timestampMs: Long = System.currentTimeMillis()
) {
    fun shortHudSummary(): String {
        val s = stage ?: "--"
        val l = level?.let { "L$it" } ?: "L?"
        val g = gold?.let { "${it}g" } ?: "?g"
        val t = timerSeconds?.let { "${it}s" } ?: ""
        return listOf(s, l, g, t).filter { it.isNotEmpty() }.joinToString(" | ")
    }

    fun debugText(): String {
        val traitsSummary = if (traits.isEmpty()) "none" else traits.joinToString(", ") { "${it.name} ${it.count}" }
        val hpSummary = if (lobbyHps.isEmpty()) "none" else lobbyHps.take(4).joinToString(", ")
        return buildString {
            appendLine("HUD: ${shortHudSummary()}")
            appendLine("Stage raw: '${rawStageText.replace('\n', ' ')}'")
            appendLine("Gold raw:  '${rawGoldText.replace('\n', ' ')}'")
            appendLine("XP raw:    '${rawLevelText.replace('\n', ' ')}' -> xp=${xp?.current}/${xp?.needed}, lvl=$level")
            appendLine("Traits:    $traitsSummary")
            appendLine("Top HPs:   $hpSummary")
        }
    }
}

class GameStateParser {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun parse(frame: Bitmap): GameState {
        val stageText = cropAndRead(frame, RoiKey.STAGE)
        val timerText = cropAndRead(frame, RoiKey.ROUND_TIMER)
        val goldText = cropAndRead(frame, RoiKey.GOLD)
        val levelText = cropAndRead(frame, RoiKey.LEVEL)
        val traitsText = cropAndRead(frame, RoiKey.TRAITS_PANEL)
        val hpText = cropAndRead(frame, RoiKey.PLAYER_HP)

        val xp = parseXp(levelText)
        val inferredLevel = xp?.inferredLevel ?: parseSimpleLevel(levelText)

        return GameState(
            stage = parseStage(stageText),
            timerSeconds = parseFirstInt(timerText, min = 0, max = 60),
            gold = parseFirstInt(goldText, min = 0, max = 250),
            xp = xp,
            level = inferredLevel,
            traits = parseTraits(traitsText),
            lobbyHps = parseLobbyHps(hpText),
            rawStageText = stageText,
            rawGoldText = goldText,
            rawLevelText = levelText,
            rawTraitsText = traitsText
        )
    }

    private suspend fun cropAndRead(frame: Bitmap, key: RoiKey): String {
        val crop = RoiConfig.get(key).cropFrom(frame)
        return try {
            recognizeText(crop)
        } finally {
            crop.recycle()
        }
    }

    private suspend fun recognizeText(bitmap: Bitmap): String =
        suspendCancellableCoroutine { cont ->
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result.text.trim())
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume("")
                }
        }

    private fun parseStage(text: String): String? {
        val regex = Regex("""([1-8])\s*[-–—]\s*([1-7])""")
        val m = regex.find(text) ?: return null
        return "${m.groupValues[1]}-${m.groupValues[2]}"
    }

    private fun parseFirstInt(text: String, min: Int, max: Int): Int? {
        val cleaned = text.replace(",", "").replace(".", "")
        val match = Regex("""\d+""").find(cleaned) ?: return null
        val value = match.value.toIntOrNull() ?: return null
        return if (value in min..max) value else null
    }

    /**
     * Suy ra cấp độ hiện tại từ chuỗi XP trên TFT Mobile (ví dụ "12/56" -> Cấp 8).
     * Bảng XP chuẩn theo các mùa TFT gần đây (có fallback gần đúng nếu Riot chỉnh nhẹ).
     */
    private fun parseXp(text: String): XpProgress? {
        val regex = Regex("""(\d{1,3})\s*/\s*(\d{1,3})""")
        val m = regex.find(text) ?: return null
        val current = m.groupValues[1].toIntOrNull() ?: return null
        val needed = m.groupValues[2].toIntOrNull() ?: return null
        if (needed <= 0 || current > needed + 4) return null

        val level = when (needed) {
            2 -> 2
            6 -> 3
            10 -> 4
            20 -> 5
            36 -> 6
            48 -> 7
            56, 60 -> 8
            80, 84 -> 9
            100 -> 10
            else -> null
        }
        return XpProgress(current = current, needed = needed, inferredLevel = level)
    }

    private fun parseSimpleLevel(text: String): Int? {
        val m = Regex("""(?:Lv|Lvl|Cấp|Cap)\s*(\d{1,2})""", RegexOption.IGNORE_CASE).find(text)
            ?: return null
        val v = m.groupValues[1].toIntOrNull() ?: return null
        return if (v in 1..10) v else null
    }

    private fun parseTraits(text: String): List<TraitState> {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val results = mutableListOf<TraitState>()
        var lastTraitName: String? = null

        for (line in lines) {
            val countMatch = Regex("""^(\d{1,2})(?:\s*/\s*\d{1,2})?$""").find(line)
            if (countMatch != null && lastTraitName != null) {
                val c = countMatch.groupValues[1].toIntOrNull() ?: continue
                results.add(TraitState(lastTraitName, c, "$lastTraitName $line"))
                lastTraitName = null
                continue
            }

            val inlineMatch = Regex("""([A-Za-zÀ-ỹ/\s]+?)\s+(\d{1,2})(?:\s*/\s*\d{1,2})?$""").find(line)
            if (inlineMatch != null) {
                val name = inlineMatch.groupValues[1].trim()
                val c = inlineMatch.groupValues[2].toIntOrNull() ?: continue
                if (name.length >= 2) {
                    results.add(TraitState(name, c, line))
                    lastTraitName = null
                }
            } else if (line.length >= 2 && !line.all { it.isDigit() }) {
                lastTraitName = line
            }
        }
        return results.take(8)
    }

    private fun parseLobbyHps(text: String): List<Int> {
        return Regex("""(\d{1,3})""")
            .findAll(text)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .filter { it in 1..100 }
            .toList()
            .sortedDescending()
            .take(8)
    }

    fun close() {
        recognizer.close()
    }
}
