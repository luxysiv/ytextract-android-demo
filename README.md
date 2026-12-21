# ytextract-demo

Demo Android APK dùng `libytextract.so` (Go core, export `YtExtract`/`YtFree`) để trích xuất YouTube streams (mọi định dạng: muxed + adaptive + HLS/DASH).

## Cách hoạt động
- `app/src/main/jniLibs/<abi>/libytextract.so`: core extractor (Go, build từ repo ytextract-go)
- `app/src/main/cpp/native-lib.c`: JNI wrapper gọi `YtExtract`/`YtFree`
- `YtNative.kt`: Kotlin bridge
- `MainActivity.kt`: nhập URL/ID -> gọi extractor trên background thread -> hiển thị JSON/streams

## Build
GitHub Actions workflow `Build APK` sẽ build debug APK và upload artifact `ytextract-demo-debug-apk`.
