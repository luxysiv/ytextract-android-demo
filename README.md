# ytextract-demo

Demo Android dùng `libytextract.so` (Go core, export `YtExtract`/`YtFree`) để trích xuất YouTube streams (muxed + adaptive + HLS/DASH) và kiểm chứng lỗi cắt ~60s / 403.

## Cách hoạt động
- `app/src/main/jniLibs/<abi>/libytextract.so`: lõi Go, **không commit vào git**; CI tải từ release `so-latest` của repo private `luxysiv/ytextract-go` bằng `gh` + secret `YT_EXTRACT_TOKEN`.
- `app/src/main/cpp/native-lib.c`: JNI wrapper gọi `YtExtract`/`YtFree`, thoát chuỗi lỗi an toàn thành JSON.
- `YtNative.kt`: Kotlin bridge, lộ rõ `loadError` nếu nạp `.so` thất bại.
- `ExtractDiagnostics.kt` / `StreamProbe.kt`: phân tích JSON và thử `Range` trên URL stream (có unit test JVM).
- `MainActivity.kt`: nhập URL/ID → extract trên background thread → hiện thống kê, danh sách stream/phụ đề, copy raw JSON, test Range/CPN, phát thử.

## Những gì demo kiểm chứng được
- **cpn**: số URL `googlevideo.com` có `cpn=` / tổng số URL; cảnh báo nếu thiếu (nguyên nhân cắt ~60s + 403 khi `Range`).
- **initRange / indexRange**: kiểm tra metadata DASH cần thiết cho ExoPlayer.
- **Test URL (Range / cpn / 403)**: gửi 3 GET `Range` (`0-1023`, `5MB`, `30MB`) tới stream đang chọn; kỳ vọng `HTTP 206` + `Content-Range`, `403` cho thấy URL hết hạn/thiếu cpn.
- **Copy raw JSON**: lấy toàn bộ kết quả của `YtExtract` để đối chiếu với PureTube.
- **Load error**: báo rõ nếu APK thiếu `.so` cho ABI của thiết bị.

## Build
CI `Build APK` chạy unit test (`:app:testDebugUnitTest`), build debug APK và đính kèm artifact `ytextract-demo-debug-apk`.

Để build local: tải 2 file `libytextract-arm64-v8a.so` và `libytextract-armeabi-v7a.so` từ release `so-latest` của `luxysiv/ytextract-go`, đặt thành `app/src/main/jniLibs/<abi>/libytextract.so`, rồi `gradle :app:assembleDebug`.
