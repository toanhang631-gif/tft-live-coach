# TFT Live Voice Coach — Android Kotlin MVP v0.2

Phiên bản đầy đủ nhất của bộ khung Android Kotlin (API 26–35) dành cho **TFT Mobile (client VN)**:

## Tính năng đã tích hợp
1. **Bắt khung hình live** (`MediaProjection` + `ForegroundService`, tương thích Android 14/15).
2. **Đọc đa vùng ROI bằng Google ML Kit OCR (offline):**
   - `STAGE` (Stage/Round ở thanh trên cùng, ví dụ `6-2`)
   - `ROUND_TIMER` (bộ đếm giây chuẩn bị)
   - `GOLD` (số vàng ở góc dưới phải trên client mobile)
   - `LEVEL` (đọc chuỗi XP như `12/56` góc dưới trái rồi **tự suy ra cấp 8**)
   - `TRAITS_PANEL` (đọc tộc/hệ đang kích như `K/DA 10`, `Vệ Sĩ 2/4`)
   - `PLAYER_HP` (đọc cột máu 8 người chơi bên phải)
3. **Bong bóng nổi kéo thả (`FloatingOverlayController`):**
   - Hiển thị nhanh `6-2 | L8 | 8g | 15s`
   - **Chạm vào chữ** để ép gọi kèo ngay lập tức (`forceCall`)
   - Nút `ON/OFF` tạm dừng và nút `✕` thoát nhanh
4. **Hiệu chỉnh ROI trực quan (`RoiCalibrationActivity`):**
   - Chọn 1 ảnh screenshot TFT của chính máy bạn để nhìn thấy toàn bộ khung cắt vàng/xanh, dịch tọa độ và lưu thẳng vào máy (không cần build lại code).
5. **Tri thức meta tách file (`assets/meta_comps.json`):**
   - Dễ sửa tên đội hình, cấp mục tiêu, đồ chuẩn và mẹo xoay bài mỗi khi Riot ra patch/mùa mới.
6. **Giọng nói tiếng Việt có Audio Ducking (`VoiceCoach`):**
   - Tự hạ nhẹ tiếng game khi cố vấn đọc lệnh.

## Cách build & chạy
1. Giải nén thư mục `tft-live-coach` và mở bằng **Android Studio** (JDK 17).
2. Chạy lên máy Android thật.
3. Trong app:
   - Bấm **1. Cấp quyền hiển thị nổi (Overlay)**.
   - (Tùy chọn) Bấm **2. Kiểm tra & Căn tọa độ ROI bằng ảnh** để khớp tuyệt đối với màn hình máy bạn.
   - Bấm **3. Bắt đầu Coach** → cho phép ghi màn hình → mở **Đấu Trường Chân Lý**.

## Bước nâng cấp tiếp theo nếu bạn muốn nhận diện cả 5 tướng trong Shop
- Cắt `SHOP_BAR` thành 5 ô bằng nhau, chạy **TensorFlow Lite (YOLOv8n / MobileNet)** hoặc **OpenCV Template Matching** với bộ ảnh chân dung tướng mùa hiện tại để đạt độ chính xác gần tuyệt đối.
