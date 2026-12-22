package com.example.ytextractdemo

import java.net.HttpURLConnection
import java.net.URL

/** Gửi các GET có Range tới URL stream để kiểm chứng lỗi cắt ~60s + 403. */
object StreamProbe {
    private const val TIMEOUT_MS = 12_000

    fun check(url: String): String {
        if (url.isBlank()) return "Không có URL để kiểm tra."
        val sb = StringBuilder()
        sb.appendLine("URL cpn=${if (ExtractDiagnostics.hasCpn(url)) "CÓ" else "THIẾU"}  googlevideo=${ExtractDiagnostics.isGoogleVideo(url)}")
        sb.appendLine(probe(url, "Range 0-1023", "bytes=0-1023"))
        sb.appendLine(probe(url, "Range 5MB", "bytes=5000000-5001023"))
        sb.appendLine(probe(url, "Range 30MB", "bytes=30000000-30001023"))
        return sb.toString().trimEnd()
    }

    private fun probe(url: String, label: String, range: String): String {
        var conn: HttpURLConnection? = null
        val t0 = System.currentTimeMillis()
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Range", range)
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }
            val status = conn.responseCode
            val contentRange = conn.getHeaderField("Content-Range")
            val contentLength = conn.getHeaderField("Content-Length")
            val body = try {
                conn.inputStream.use { it.readBytes().size }
            } catch (_: Throwable) {
                -1
            }
            ExtractDiagnostics.formatProbe(label, status, contentRange, contentLength, System.currentTimeMillis() - t0) +
                "  read=$body B"
        } catch (t: Throwable) {
            "$label: lỗi ${t.javaClass.simpleName}: ${t.message}"
        } finally {
            conn?.disconnect()
        }
    }
}
