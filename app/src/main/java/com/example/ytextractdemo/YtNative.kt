package com.example.ytextractdemo

object YtNative {
    init {
        // Nạp thư viện Go trước để JNI wrapper có thể resolve symbol lúc runtime.
        try {
            System.loadLibrary("ytextract")
        } catch (_: Throwable) {
            // fallback: trên một số trường hợp loader vẫn tìm được qua dependency bình thường
        }
        System.loadLibrary("ytextract_jni")
    }

    external fun extract(urlOrId: String): String
}
