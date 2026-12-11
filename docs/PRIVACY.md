# Quyền riêng tư & dữ liệu

EchoCap ghi lại **lời nói thật** của người xung quanh và của nội dung đang phát. Tài liệu này mô tả
chính xác dữ liệu đi đâu.

## Ở lại trên thiết bị

| Dữ liệu | Vị trí | Ghi chú |
|---|---|---|
| Lịch sử phụ đề | Room `echocap_history.db` | Giữ 90 ngày, xoá được từng dòng hoặc toàn bộ (có xác nhận) |
| Tuỳ chọn UI | DataStore `datastore/echocap_preferences` | Cỡ chữ, độ đậm, ngôn ngữ… |
| Gói Vosk | `files/vosk_models/` | Tải từ alphacephei.com, không chứa dữ liệu người dùng |
| Âm thanh gốc | RAM (`PcmRollingBuffer`, ~5 s) | Chỉ để đối chiếu; không ghi ra file |

Ẩn danh/bảo vệ:
- Không có analytics, không có crash reporting, không có SDK quảng cáo.
- **Không** sao lưu transcript hay gói model lên Google Drive: xem `app/src/main/res/xml/backup_rules.xml`
  và `data_extraction_rules.xml`.
- Người dùng có thể tắt lưu lịch sử (`Tắt lưu lịch sử`) — khi đó transcript chỉ nằm trong RAM.

## Rời khỏi thiết bị (chỉ khi bật AI)

- Chế độ **AI đa ngôn ngữ** / **Offline + AI** gửi các đoạn âm thanh ngắn (0,9–3,8 s, PCM 16 kHz) và bản
  nháp Vosk tới **Firebase AI Logic (Gemini)** để nhận dạng/sửa lỗi/dịch, kèm App Check.
- Chế độ **100% Offline (Vosk)** không gửi gì ra ngoài; chỉ cần mạng khi tải gói model.
- Nội dung gửi đi tuân theo chính sách dữ liệu của Google Cloud/Firebase; ứng dụng không lưu bản sao.
- Không có API key nào nằm trong APK.

## Quyền

| Quyền | Dùng để |
|---|---|
| `RECORD_AUDIO` | Thu micro / âm thanh hệ thống |
| `FOREGROUND_SERVICE*`, `POST_NOTIFICATIONS` | Chạy phụ đề nền với thông báo điều khiển |
| `SYSTEM_ALERT_WINDOW` | Hiển thị thanh phụ đề trên ứng dụng khác |
| `VIBRATE` | Cảnh báo âm thanh lớn cho người khiếm thính |
| `WAKE_LOCK` | Giữ CPU hoạt động khi màn hình tắt |

## Trách nhiệm của người dùng

Ghi âm cuộc hội thoại có thể cần sự đồng ý của người tham gia theo pháp luật địa phương. Ứng dụng hiển
thị thông báo foreground service trong suốt thời gian thu để mọi người xung quanh biết.
