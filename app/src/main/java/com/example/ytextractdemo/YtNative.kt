package com.example.ytextractdemo

object YtNative {
    /** Lỗi nạp libytextract.so / libytextract_jni.so, để UI báo rõ thay vì im lặng. */
    val loadError: String? by lazy {
        try {
            // Nạp lõi Go trước để JNI wrapper resolve YtExtract/YtFree lúc runtime.
            System.loadLibrary("ytextract")
            System.loadLibrary("ytextract_jni")
            null
        } catch (t: Throwable) {
            "${t.javaClass.simpleName}: ${t.message}"
        }
    }

    external fun extract(urlOrId: String): String
}
