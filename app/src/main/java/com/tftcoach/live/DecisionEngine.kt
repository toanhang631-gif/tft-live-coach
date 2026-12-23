package com.tftcoach.live

/**
 * Bộ não gọi kèo theo luật + tri thức meta JSON.
 * Ưu tiên: không ảo giác, ngắn gọn kiểu shot-call, tránh nói lặp.
 */
class DecisionEngine(private val metaKb: MetaKnowledgeBase) {
    private var lastStageSpoken: String? = null
    private var lastUrgencyStage: String? = null
    private var lastCompAnnounced: String? = null
    private var lastCallTimeMs: Long = 0L
    private val minCooldownMs = 5_000L

    fun evaluate(state: GameState): String? {
        val now = System.currentTimeMillis()
        if (now - lastCallTimeMs < minCooldownMs) return null

        val stage = state.stage
        val timer = state.timerSeconds
        val gold = state.gold
        val level = state.level
        val comp = metaKb.matchComp(state.traits)

        // 1. Nhắc nhanh khi còn <= 5 giây chuẩn bị giao tranh (chỉ 1 lần mỗi round)
        if (stage != null && timer != null && timer in 1..5 && lastUrgencyStage != stage) {
            lastUrgencyStage = stage
            lastCallTimeMs = now
            return "Năm giây nữa đánh. Chốt xếp bài và lắp đồ dư ngay."
        }

        // 2. Gọi kèo theo Stage khi qua round mới
        if (stage != null && stage != lastStageSpoken) {
            val call = buildStageCall(stage, gold, level, comp)
            if (call != null) {
                lastStageSpoken = stage
                lastCallTimeMs = now
                return call
            }
        }

        // 3. Nếu phát hiện rõ tộc/hệ chủ đạo lần đầu -> gợi ý ngắn định hướng bài
        if (comp != null && comp.name != lastCompAnnounced) {
            val highTrait = state.traits.firstOrNull { t ->
                comp.keywords.any { kw -> t.name.contains(kw, ignoreCase = true) } && t.count >= 4
            }
            if (highTrait != null) {
                lastCompAnnounced = comp.name
                lastCallTimeMs = now
                return "Đang kích ${comp.name}. ${comp.tip}"
            }
        }

        return null
    }

    /** Khi người dùng bấm nút gọi kèo nhanh trên bong bóng nổi */
    fun forceCall(state: GameState): String {
        val comp = metaKb.matchComp(state.traits)
        val stagePart = state.stage?.let { "Stage ${it.replace("-", " ")}." } ?: ""
        val econPart = when {
            state.gold == null -> ""
            state.gold >= 50 -> "Đang trên mốc năm mươi vàng, dùng tiền dư lên cấp hoặc roll chậm."
            state.gold >= 30 -> "Vàng ${state.gold}, ưu tiên giữ lợi tức ba mươi trừ khi sắp mất máu nặng."
            else -> "Vàng thấp, chỉ ${state.gold}, hạn chế roll thêm để hồi kinh tế."
        }
        val levelPart = state.level?.let { "Cấp $it." } ?: ""
        val compPart = comp?.let { "Bài ${it.name}: ${it.tip}" } ?: "Chưa chốt rõ tộc hệ lớn, ưu tiên giữ máu."

        return listOf(stagePart, levelPart, econPart, compPart)
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }

    private fun buildStageCall(
        stage: String,
        gold: Int?,
        level: Int?,
        comp: MetaCompGuide?
    ): String? {
        return when (stage) {
            "2-1" -> "Hai một. Đánh chuỗi thắng thì lên bốn, muốn tích tiền thì giữ cấp chọn lõi kinh tế."
            "2-5" -> if ((level ?: 0) < 5) "Hai năm. Cân nhắc lên năm giữ chuỗi thắng." else "Giữ nguyên đội hình tích mốc vàng."
            "3-2" -> if ((gold ?: 0) >= 30) "Ba hai. Lên sáu, roll nhẹ nếu bàn yếu." else "Ba hai. Giữ tiền hồi kinh tế trước khi roll."
            "4-1", "4-2" -> {
                val target = comp?.targetLevel ?: 8
                if ((level ?: 0) < target) "Bốn hai. Canh mốc tiền lên cấp $target để chốt khung." else "Đã đủ cấp, roll tìm chủ lực hai sao."
            }
            "5-1" -> "Năm một. Check nhà đối thủ, xếp lại vị trí né khống chế."
            "6-1", "6-2" -> "Cuối trận rồi. Đổi góc chủ lực liên tục né nhà top đầu."
            else -> null
        }
    }
}
