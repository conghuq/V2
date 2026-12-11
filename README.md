# EchoCap — Live Caption Offline & Đa Ngôn Ngữ cho Android

[![CI](https://github.com/conghuq/V2/actions/workflows/ci.yml/badge.svg)](https://github.com/conghuq/V2/actions/workflows/ci.yml)

EchoCap hiển thị phụ đề trực tiếp (live caption) dạng thanh nổi cho **mọi nguồn âm thanh**: video,
trình duyệt, nhạc và micro môi trường — với chế độ **offline trên thiết bị** (Vosk ASR) và chế độ
**AI đa ngôn ngữ** (Firebase AI Logic). Ứng dụng được thiết kế cho người khiếm thính: tương phản cao,
cảnh báo âm thanh lớn bằng rung + nháy viền, và dịch song ngữ tuỳ chọn.

<p align="center">
  <img src="docs/images/echocap-screenshot.jpg" alt="EchoCap đang tạo phụ đề cho video tiếng Anh" width="320" />
</p>

## Tính năng

- **Nhận diện offline độ trễ thấp (Vosk)**: xử lý PCM 16 kHz ngay trên CPU thiết bị, không cần mạng.
- **Thu âm thanh hệ thống** (`AudioPlaybackCapture` + `MediaProjection`, Android 10+) kể cả khi tắt loa;
  hoặc **Micro**, hoặc **kết hợp cả hai** (hai luồng thu độc lập, trộn theo mẫu).
- **Tự nhận diện ngôn ngữ**: mặc định `Tự động`, tự đổi gói offline hoặc chuyển sang AI khi cần.
- **Đối chiếu bằng AI**: gửi đoạn PCM ngắn kèm bản nháp Vosk để sửa lỗi nghe nhầm và dịch song ngữ
  (8 ngôn ngữ: vi, en, ja, ko, zh, fr, es, de) với JSON schema + model dự phòng.
- **Trợ năng**: cỡ chữ 14–30 sp, độ đậm nền, sóng âm 5 vạch, nhãn `[Giọng nói] / [Nhạc] / [Âm thanh lớn]`,
  rung + nháy hổ phách khi có âm thanh lớn đột ngột.
- **Lịch sử & xuất `.SRT`** (Room), xuất theo **từng phiên** với mốc thời gian chuẩn.

## Yêu cầu môi trường

| Thành phần | Phiên bản |
|---|---|
| JDK | 21 (Temurin) |
| Android SDK | Platform **36** (`compileSdk 36`, `minSdk 24`, `targetSdk 36`) |
| Gradle | đi kèm qua wrapper (`./gradlew`, Gradle 9.3.1) |
| Thiết bị | Android 10+ cho thu âm thanh hệ thống; Android 7+ cho micro |

## Build

```bash
git clone https://github.com/conghuq/V2.git
cd V2

# Debug (không cần keystore riêng — dùng debug keystore mặc định của Android)
./gradlew assembleDebug
# -> app/build/outputs/apk/debug/app-debug.apk
```

### Build bản release (có ký)

`assembleRelease` chỉ ký khi có đủ thông tin; nếu thiếu, build vẫn chạy nhưng APK **không được ký**
(không cài được) và Gradle in cảnh báo. Không có mật khẩu nào được hard-code trong repo.

```bash
export KEYSTORE_PATH=/duong/dan/my-upload-key.jks
export STORE_PASSWORD=...        # hoặc -Pechocap.storePassword=...
export KEY_PASSWORD=...          # hoặc -Pechocap.keyPassword=...
export KEY_ALIAS=upload          # tuỳ chọn, mặc định "upload"
./gradlew assembleRelease
```

Bật R8 (mặc định tắt để tránh rủi ro khi chưa QA):

```bash
./gradlew assembleRelease -Pechocap.enableR8=true
```

Quy tắc keep cho Vosk/JNA, Room và Firebase đã có trong `app/proguard-rules.pro`; **luôn kiểm tra
nhận diện + dịch trên thiết bị thật** sau khi bật R8.

### Phiên bản build

```bash
./gradlew assembleDebug -Pechocap.versionCode=42 -Pechocap.versionName=1.2.3
```

## Kiểm thử

```bash
./gradlew testDebugUnitTest   # JVM tests, không cần thiết bị
./gradlew lintDebug           # Android lint
./gradlew connectedDebugAndroidTest   # cần thiết bị/emulator
```

Bộ test JVM bao phủ phần dễ sai nhất và không phụ thuộc Android: `AudioResampler` (chống aliasing,
giữ pha giữa các chunk), `HybridMixer`, `SrtFormatter`, `LanguageCodes`, `ZipSafeExtractor`,
`CaptionSessionBus`. CI chạy `testDebugUnitTest` + `lintDebug` cho **mọi pull request**.

## Cấu trúc dự án

```
app/src/main/java/com/example/
├── MainActivity.kt                 # Nav + quyền + chọn nguồn âm thanh
├── ai/                             # App Check, Gemini (schema JSON, fallback model)
├── asr/                            # Vosk engine, tải/giải nén model, fallback SpeechRecognizer
├── audio/                          # AudioResampler, HybridMixer, PcmRollingBuffer, AudioAnalyzer
├── data/                           # Room (lịch sử), DataStore (tuỳ chọn), SrtFormatter
├── model/                          # Kiểu dữ liệu, danh sách ngôn ngữ, LanguageCodes
├── overlay/                        # Thanh phụ đề nổi (Compose trong WindowManager)
├── service/                        # ForegroundService + CaptionSessionBus
└── ui/                             # ViewModel + 4 màn hình Compose
```

Chi tiết luồng dữ liệu và các quyết định thiết kế: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

## Firebase & App Check

- `app/google-services.json` trỏ tới project Firebase của bản phát hành này. Nếu bạn fork và dùng
  project khác, thay file này bằng file của bạn và đăng ký **SHA-1/SHA-256** của keystore.
- `app/src/main/res/values/firebase_applet_config.xml` chứa **reCAPTCHA site key** (khoá công khai,
  không phải bí mật). Thiếu key này thì App Check không khởi tạo và mọi lời gọi AI sẽ bị từ chối.
- Debug build dùng `DebugAppCheckProviderFactory`; truyền token qua intent extra
  `FIREBASE_APPCHECK_DEBUG_TOKEN` khi cần, token được ghi vào SharedPreferences của App Check.

Không có `GEMINI_API_KEY` nào trong APK: mọi lời gọi AI đi qua Firebase AI Logic + App Check.

## Quyền riêng tư

Phụ đề là bản ghi lời nói thật. Xem [`docs/PRIVACY.md`](docs/PRIVACY.md): dữ liệu nào ở lại thiết bị,
dữ liệu nào được gửi tới Firebase khi bật chế độ AI, và những gì **không** được sao lưu lên cloud.

## Gói ngôn ngữ offline

Các gói Vosk (32–82 MB/gói) **không** được commit. Người dùng tải trong tab **Gói Offline**; file được
giải nén an toàn (chống zip-slip, giới hạn dung lượng) vào bộ nhớ riêng của ứng dụng. Tải xuống được
tuần tự hoá, kiểm tra dung lượng trống trước khi bắt đầu.

## Xử lý sự cố

| Hiện tượng | Nguyên nhân thường gặp |
|---|---|
| Không có phụ đề khi thu âm thanh hệ thống | Ứng dụng nguồn chặn capture (DRM, `allowAudioPlaybackCapture=false`), hoặc chưa cấp MediaProjection |
| "Thiết bị thu âm thanh bị ngắt" | Cuộc gọi/tai nghe Bluetooth chiếm mic, hoặc phiên chiếu bị hệ thống dừng — bật lại phụ đề |
| Phụ đề không hiện trên màn hình khác | Chưa cấp `SYSTEM_ALERT_WINDOW` (hiển thị trên ứng dụng khác) |
| Nhận diện sai ngôn ngữ | Chưa tải gói offline tương ứng và đang ở chế độ `100% Offline`; dùng `Tự động` hoặc `AI đa ngôn ngữ` |
| Dịch không xuất hiện | App Check/reCAPTCHA chưa cấu hình, hoặc đang ở chế độ offline thuần |

## Đóng góp

1. `./gradlew testDebugUnitTest lintDebug` phải xanh.
2. Giữ logic thuần (audio/DSP, format, mã ngôn ngữ) **không phụ thuộc Android** để còn test được.
3. Đổi schema Room phải kèm migration + cập nhật `app/schemas` (đã bật `exportSchema`).

## Trước khi phát hành lên cửa hàng

1. **Chọn giấy phép** (xem mục dưới) và thêm `LICENSE`.
2. **`applicationId`**: hiện là `com.aistudio.echocap.vxqrmk` (không thể đổi sau khi phát hành lần đầu).
   Nếu đây là sản phẩm riêng, hãy đổi sang domain của bạn **trước** bản phát hành đầu tiên và cập nhật
   `google-services.json`.
3. **Keystore upload** + `KEYSTORE_PATH`/`STORE_PASSWORD`/`KEY_PASSWORD` trong CI secrets.
4. **Bản địa hoá**: xem [`docs/I18N.md`](docs/I18N.md) — còn ~140 chuỗi tiếng Việt ở tầng màn hình.
5. **Compose BOM**: đang ghim `2024.09.00`; nên nâng lên bản tương ứng Kotlin/AGP và chạy lại test.
6. **R8**: chạy một bản `-Pechocap.enableR8=true` trên thiết bị thật trước khi phát hành.

## Giấy phép

Repo chưa có tệp `LICENSE`: **chủ sở hữu cần chọn giấy phép** trước khi phát hành công khai.
Giấy phép của các thành phần bên thứ ba (font, Vosk, Firebase) được liệt kê trong
[`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
