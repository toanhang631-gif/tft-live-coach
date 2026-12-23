package com.tftcoach.live

/**
 * Danh sách câu hỏi bấm 1 chạm trên menu nổi.
 * Mỗi câu hỏi gửi prompt chuyên biệt giúp Vision AI soi ĐÚNG chỗ,
 * nhanh hơn và giảm tối đa ảo giác so với hỏi chung chung.
 */
enum class CoachQuestion(val label: String, val focusPrompt: String) {
    BUY_UNIT(
        label = "Mua tướng nào?",
        focusPrompt = "CHỈ tập trung nhìn 5 ô Shop đang mở (và ghế dự bị/bàn cờ). Cho biết nên MUA tướng nào, có lên 2 sao/3 sao hay kích tộc hệ nào. Nếu shop chưa mở thì nhắc mở shop."
    ),
    SELL_UNIT(
        label = "Có nên bán tướng?",
        focusPrompt = "CHỈ tập trung nhìn ghế dự bị, bàn cờ và số vàng. Cho biết nên BÁN tướng nào để lấy mốc lợi tức (10/20/30/40/50) hoặc dọn chỗ giữ tướng khác."
    ),
    BOARD_SWAP(
        label = "Cho ai lên sân?",
        focusPrompt = "CHỈ tập trung so sánh tướng đang đứng trên sân với tướng trên ghế dự bị. Đề xuất cụ thể đưa con nào VÀO thay con nào (hoặc sắp lại vị trí) để mạnh hơn ngay round này."
    ),
    ITEMS(
        label = "Ghép / chuyển đồ gì?",
        focusPrompt = "CHỈ tập trung nhìn kho mảnh đồ bên trái và đồ đang cầm trên tướng. Nói rõ nên GHÉP món nào cho tướng nào ngay (hoặc giữ mảnh chờ), và có nên CHUYỂN đồ sang chủ lực mới không."
    ),
    AUGMENT(
        label = "Chọn lõi nào?",
        focusPrompt = "CHỈ tập trung đọc 3 thẻ Lõi công nghệ (trái / giữa / phải) đang hiện trên màn hình. Chọn đúng 1 lõi mạnh nhất với đội hình hiện tại và nói lý do trong 3-5 chữ."
    ),
    CAROUSEL(
        label = "Đi chợ lấy gì?",
        focusPrompt = "CHỈ tập trung nhìn vòng đi chợ (carousel) và form bài/đồ hiện có. Nói rõ ưu tiên số 1 và số 2 mảnh trang bị (hoặc tướng) nào nên lao vào lấy ngay."
    ),
    SHOULD_ROLL(
        label = "Có nên roll không?",
        focusPrompt = "Nhìn số vàng, máu, cấp hiện tại và bàn cờ. Trả lời thẳng: NÊN roll hay KHÔNG roll? Nếu roll thì roll xuống bao nhiêu vàng, tìm đúng con gì."
    ),
    SHOULD_LEVEL(
        label = "Có nên lên cấp?",
        focusPrompt = "Nhìn Stage, cấp/XP hiện tại, số vàng và máu. Trả lời thẳng: LÊN CẤP NGAY hay CHỜ? Nếu lên cấp thì bỏ thêm con nào vào sân."
    ),
    FULL_SCAN(
        label = "Soi tổng thể",
        focusPrompt = "Nhìn nhanh toàn màn hình và ra tối đa 2 lệnh quan trọng nhất cần làm NGAY trong vòng này (mua/bán/ghép đồ/lên cấp/xếp bài)."
    )
}
