# Kiến trúc EchoCap

## 1. Luồng âm thanh

```
AudioPlaybackCapture (system)        Micro (VOICE_RECOGNITION)
        │ AudioRecord.read()                 │ AudioRecord.read()
        ▼                                    ▼
  producer coroutine (IO)              producer coroutine (IO)
  AudioResampler 48k/44.1k → 16k mono  AudioResampler (thường là no-op)
        └──────────────┬─────────────────────┘
                       ▼
              framesChannel (Channel<TaggedPcmFrame>)
                       ▼
        HybridMixer (chỉ ở chế độ kết hợp) → publishAudioChunk()
                       │
      ┌────────────────┼───────────────────────────┐
      ▼                ▼                           ▼
 AudioAnalyzer    PcmRollingBuffer            pcmChannel (capacity 64, drop-oldest)
 (sóng/dB/cue)    5 s âm thanh gốc                    │
                                                      ▼
                                            consumer coroutine (Default)
                                     ┌────────────────┴───────────────┐
                                     ▼                                ▼
                            Vosk recognizer                  AI verification
                            partial/final                    (Gemini, schema JSON)
                                     └──────────────┬─────────────────┘
                                                    ▼
                                            CaptionSessionBus
                                        (StateFlow nguồn duy nhất)
                                       ┌────────────┴─────────────┐
                                       ▼                          ▼
                                Studio UI (Compose)        Floating overlay (WMS)
```

### Vì sao mỗi nguồn có producer riêng
`AudioRecord.read()` là blocking. Đọc lần lượt hai thiết bị trong một vòng lặp khiến mỗi vòng mất
~120 ms trong khi mỗi luồng chỉ sinh 60 ms dữ liệu → ring buffer phần cứng tràn dần, độ trễ tăng vô hạn.
Tách producer theo luồng và trộn bằng `HybridMixer` (ghép theo mẫu, bỏ qua luồng bị "chết") giữ độ trễ
không đổi.

### Vì sao resampler có trạng thái
Downsample 48 kHz → 16 kHz cần lọc chống aliasing; nếu không, năng lượng > 8 kHz bị gập vào dải tiếng
nói. Ngoài ra, nếu mỗi chunk 60 ms lại khởi động lại phép nội suy thì thời lượng trôi dần. `AudioResampler`
giữ pha + phần đuôi chưa dùng, nên N chunk cho cùng thời lượng như một lần xử lý.

### Vì sao chỉ một `Mutex`/semaphore cho AI
Mỗi request AI mất 1–18 s. Không giới hạn số request đồng thời sẽ (a) đốt quota, (b) cho kết quả về sai
thứ tự. Hiện tại: tối đa 2 request chạy song song, tối đa 3 request chờ; quá tải thì **bỏ clip** thay vì
xếp hàng — phụ đề đến muộn 20 s còn tệ hơn không có.

## 2. Trạng thái phiên

`CaptionSessionBus` (singleton trong process) là nguồn sự thật duy nhất cho service, overlay và UI:

| Hàm | Ngữ nghĩa |
|---|---|
| `setStarting` | Bắt đầu **phiên mới**: xoá transcript cũ, reset trạng thái |
| `setRunning` / `setPaused` | Chuyển trạng thái, giữ transcript |
| `commitSegment` | Thêm dòng, giữ tối đa 60 dòng gần nhất |
| `setStopped` | Kết thúc phiên nhưng **giữ transcript** (chỉ phiên mới hoặc "xoá phiên" mới xoá) |
| `setError` | Trạng thái lỗi cho UI/overlay |

Quy ước này để việc dừng thu không làm mất phụ đề — kể cả khi người dùng đã tắt lưu lịch sử.

## 3. Lưu trữ

- **Room** (`CaptionHistoryDatabase`, `exportSchema = true`, schema trong `app/schemas`).
  - UI chỉ đọc 300 dòng gần nhất (`observeRecentEntries`).
  - Xuất `.SRT` đọc **toàn bộ** dòng của phiên mới nhất qua `entriesForSession` (không dùng chung query
    của UI), mốc thời gian tính từ đầu phiên để file bắt đầu ở `00:00:00,000`.
  - Giữ tối đa 90 ngày (`RETENTION_DAYS`), dọn khi bắt đầu phiên.
  - **Không** dùng `fallbackToDestructiveMigration()`: mất transcript là mất dữ liệu thật của người dùng.
- **DataStore** (`PreferencesRepository`): tuỳ chọn UI, clamp giá trị khi đọc/ghi.
- **File**: `files/vosk_models/<code>/` cho gói offline (giải nén qua `ZipSafeExtractor`).

## 4. Vòng đời service

- `START_NOT_STICKY`: MediaProjection không thể tái sử dụng sau khi process chết (Android 14+ yêu cầu
  cấp quyền mới mỗi lần), nên service **không** tự hồi sinh; intent `null` → dừng ngay.
- `startForeground` **trước** `getMediaProjection` với đúng `foregroundServiceType`
  (`mediaProjection` / `microphone`).
- `PARTIAL_WAKE_LOCK` chỉ giữ trong lúc phiên chạy, trả lại khi dừng/tạm dừng huỷ phiên.
- Overlay: mọi thao tác `WindowManager` được đẩy về main thread ngay trong `FloatingCaptionOverlay`,
  vì `show()`/`dismiss()` có thể được gọi từ coroutine của service.

## 5. Lỗi & phục hồi

| Lỗi | Xử lý |
|---|---|
| `AudioRecord.read()` = `ERROR_DEAD_OBJECT` (-6) | Thông báo + dừng phiên (không spin CPU) |
| Lỗi đọc khác | Đếm; quá 10 lần liên tiếp → thông báo + dừng |
| `read()` = 0 | `delay(5)` — tránh vòng lặp nóng |
| AI timeout/lỗi tạm thời | Model dự phòng; vẫn lỗi → giữ kết quả Vosk + notice |
| AI lỗi không tạm thời (400/401/403) | Không fallback; hiển thị notice (thường là App Check) |
| Thiếu gói offline | Chuyển sang AI, hoặc SpeechRecognizer cho micro |

## 6. Những chỗ cố tình chưa làm

- `StudioScreen.kt` (~45 KB) và `LiveCaptionService.kt` (~1 000 dòng) vẫn là file lớn; phần DSP/format/mã
  ngôn ngữ đã được tách thành module thuần để test, phần còn lại nên tách tiếp thành
  `AudioCaptureController` / `CaptionEngine`.
- Chuỗi tiếng Việt ở tầng màn hình chưa đưa vào `strings.xml` (xem `docs/I18N.md`).
- Compose BOM đang ghim `2024.09.00` trong khi Kotlin/AGP mới hơn; nên nâng BOM và chạy lại bộ test.
