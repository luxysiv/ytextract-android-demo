package com.example.ytextractdemo

import org.json.JSONObject

/**
 * Phân tích JSON từ libytextract.so để vừa hiển thị vừa kiểm chứng các điểm
 * dễ hỏng: cpn trên URL googlevideo, init/index range, HLS/DASH, phụ đề.
 * Tách khỏi Activity để chạy unit test trên JVM mà không cần thiết bị.
 */
data class ExtractSummary(
    val title: String,
    val videoId: String,
    val author: String,
    val durationSec: Long,
    val isLive: Boolean,
    val streamCount: Int,
    val muxedCount: Int,
    val videoOnlyCount: Int,
    val audioOnlyCount: Int,
    val cpnCount: Int,
    val initRangeCount: Int,
    val indexRangeCount: Int,
    val captionCount: Int,
    val googleVideoCount: Int,
    val report: String
) {
    val allGoogleVideoHaveCpn: Boolean get() = googleVideoCount > 0 && cpnCount == googleVideoCount
}

object ExtractDiagnostics {
    private val CPN_RE = Regex("[?&]cpn=[^&]+")

    fun hasCpn(url: String): Boolean = CPN_RE.containsMatchIn(url)

    fun isGoogleVideo(url: String): Boolean = url.contains("googlevideo.com")

    fun streamKind(s: JSONObject): String = when {
        s.optString("mimeType").contains("mpegURL") -> "HLS"
        s.optString("mimeType").contains("dash") -> "DASH"
        s.optBoolean("isMuxed") -> "muxed"
        s.optBoolean("isVideo") && !s.optBoolean("isAudio") -> "video-only"
        s.optBoolean("isAudio") && !s.optBoolean("isVideo") -> "audio-only"
        else -> "stream"
    }

    /** Danh sách lựa chọn phát: HLS/DASH trước (nếu có), sau đến các format trực tiếp. */
    fun playableStreams(obj: JSONObject): List<JSONObject> {
        val out = mutableListOf<JSONObject>()
        val hls = obj.optString("hlsManifestUrl")
        val dash = obj.optString("dashManifestUrl")
        if (hls.isNotEmpty()) {
            out += JSONObject().apply {
                put("itag", 0)
                put("url", hls)
                put("mimeType", "application/x-mpegURL")
                put("qualityLabel", "HLS manifest")
                put("isVideo", true)
                put("isAudio", true)
                put("isMuxed", true)
            }
        }
        if (dash.isNotEmpty()) {
            out += JSONObject().apply {
                put("itag", 0)
                put("url", dash)
                put("mimeType", "application/dash+xml")
                put("qualityLabel", "DASH manifest")
                put("isVideo", true)
                put("isAudio", true)
                put("isMuxed", true)
            }
        }
        obj.optJSONArray("streams")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { out += it }
            }
        }
        return out
    }

    fun streamLabel(s: JSONObject): String {
        val q = s.optString("qualityLabel").ifEmpty { s.optString("audioQuality").ifEmpty { "audio" } }
        val mime = s.optString("mimeType").substringBefore(';')
        val extra = buildString {
            if (s.optInt("height") > 0) append(" ${s.optInt("height")}p")
            if (s.optInt("fps") > 0) append(" ${s.optInt("fps")}fps")
            if (hasCpn(s.optString("url"))) append(" cpn✓")
        }
        return "$q [${streamKind(s)}] $mime$extra itag=${s.optInt("itag")}"
    }

    /** Vị trí mặc định: muxed mp4 > muxed > HLS > đầu tiên. */
    fun preferredStreamIndex(streams: List<JSONObject>): Int =
        streams.indexOfFirst { it.optBoolean("isMuxed") && it.optString("mimeType").contains("mp4") && it.optInt("itag") != 0 }
            .takeIf { it >= 0 }
            ?: streams.indexOfFirst { it.optBoolean("isMuxed") && it.optInt("itag") != 0 }.takeIf { it >= 0 }
            ?: streams.indexOfFirst { it.optString("mimeType").contains("mpegURL") }.takeIf { it >= 0 }
            ?: 0

    fun captionLabels(captions: List<JSONObject>): List<String> =
        captions.map { c ->
            val name = c.optString("name").ifEmpty { c.optString("languageCode") }
            val auto = if (c.optBoolean("isAuto")) " (auto)" else ""
            "$name$auto [${c.optString("languageCode")}]"
        }

    fun summarize(json: String): ExtractSummary {
        val obj = JSONObject(json)
        val arr = obj.optJSONArray("streams")
        val capArr = obj.optJSONArray("captions")
        var muxed = 0
        var videoOnly = 0
        var audioOnly = 0
        var cpn = 0
        var googleVideo = 0
        var initRange = 0
        var indexRange = 0
        val count = arr?.length() ?: 0
        if (arr != null) {
            for (i in 0 until count) {
                val s = arr.optJSONObject(i) ?: continue
                val url = s.optString("url")
                when (streamKind(s)) {
                    "muxed" -> muxed++
                    "video-only" -> videoOnly++
                    "audio-only" -> audioOnly++
                }
                if (isGoogleVideo(url)) {
                    googleVideo++
                    if (hasCpn(url)) cpn++
                }
                if (s.optJSONObject("initRange") != null) initRange++
                if (s.optJSONObject("indexRange") != null) indexRange++
            }
        }
        val report = buildString {
            appendLine("Title: ${obj.optString("title")}")
            appendLine("VideoId: ${obj.optString("videoId")}")
            appendLine("Author: ${obj.optString("author")}")
            appendLine("Duration: ${obj.optLong("durationSec")}s   Live: ${obj.optBoolean("isLive")}")
            val hls = obj.optString("hlsManifestUrl")
            val dash = obj.optString("dashManifestUrl")
            if (hls.isNotEmpty()) appendLine("HLS: ${hls.take(140)}")
            if (dash.isNotEmpty()) appendLine("DASH: ${dash.take(140)}")
            appendLine("Streams: $count (muxed=$muxed video-only=$videoOnly audio-only=$audioOnly)  Captions: ${capArr?.length() ?: 0}")
            appendLine("cpn: $cpn/$googleVideo googlevideo URLs   initRange=$initRange indexRange=$indexRange")
            if (googleVideo > 0 && cpn < googleVideo) {
                appendLine("CẢNH BÁO: có URL googlevideo thiếu cpn (dễ bị cắt ~60s + 403 khi Range).")
            }
            if (count == 0) {
                appendLine("(Không có stream URL trực tiếp; thử HLS/DASH ở danh sách chất lượng nếu có.)")
            }
        }
        return ExtractSummary(
            title = obj.optString("title"),
            videoId = obj.optString("videoId"),
            author = obj.optString("author"),
            durationSec = obj.optLong("durationSec"),
            isLive = obj.optBoolean("isLive"),
            streamCount = count,
            muxedCount = muxed,
            videoOnlyCount = videoOnly,
            audioOnlyCount = audioOnly,
            cpnCount = cpn,
            initRangeCount = initRange,
            indexRangeCount = indexRange,
            captionCount = capArr?.length() ?: 0,
            googleVideoCount = googleVideo,
            report = report
        )
    }

    /** Diễn giải kết quả GET có Range để kiểm chứng URL không bị 403 giữa bài. */
    fun formatProbe(label: String, status: Int, contentRange: String?, contentLength: String?, elapsedMs: Long): String =
        "$label: HTTP $status  Content-Range=${contentRange.orEmpty()}  Content-Length=${contentLength.orEmpty()}  (${elapsedMs}ms)" +
            when (status) {
                206 -> " ✓ Range OK"
                200 -> " ⚠ server bỏ qua Range"
                403 -> " ✗ 403 (URL hết hạn / thiếu cpn / PO token)"
                else -> ""
            }
}
