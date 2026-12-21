package com.example.ytextractdemo

import android.app.Activity
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.VideoView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var streams: List<JSONObject> = emptyList()
    private var captions: List<JSONObject> = emptyList()
    private var selectedStream: JSONObject? = null
    private var selectedCaption: JSONObject? = null
    private var audioPlayer: MediaPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val input = findViewById<EditText>(R.id.inputUrl)
        val btn = findViewById<Button>(R.id.btnExtract)
        val btnPlay = findViewById<Button>(R.id.btnPlay)
        val out = findViewById<TextView>(R.id.output)
        val outFormats = findViewById<TextView>(R.id.formats)
        val videoView = findViewById<VideoView>(R.id.videoView)
        val qualitySpinner = findViewById<Spinner>(R.id.qualitySpinner)
        val captionSpinner = findViewById<Spinner>(R.id.captionSpinner)

        input.setText("https://www.youtube.com/watch?v=dQw4w9WgXcQ")

        btn.setOnClickListener {
            val url = input.text.toString().trim()
            if (url.isEmpty()) return@setOnClickListener
            btn.isEnabled = false
            btnPlay.isEnabled = false
            out.text = "Extracting..."
            outFormats.text = ""
            executor.execute {
                val result = try {
                    YtNative.extract(url)
                } catch (t: Throwable) {
                    "{\"error\":\"${t.javaClass.simpleName}: ${t.message}\"}"
                }
                mainHandler.post {
                    handleExtractResult(result, out, outFormats, qualitySpinner, captionSpinner, btnPlay)
                    btn.isEnabled = true
                }
            }
        }

        qualitySpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedStream = streams.getOrNull(position)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) { selectedStream = null }
        }
        captionSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedCaption = captions.getOrNull(position - 1) // 0 = none
            }
            override fun onNothingSelected(parent: AdapterView<*>?) { selectedCaption = null }
        }

        btnPlay.setOnClickListener {
            val stream = selectedStream ?: return@setOnClickListener
            playStream(stream, selectedCaption, videoView, out)
        }
    }

    private fun handleExtractResult(
        json: String,
        out: TextView,
        outFormats: TextView,
        qualitySpinner: Spinner,
        captionSpinner: Spinner,
        btnPlay: Button
    ) {
        try {
            val obj = JSONObject(json)
            if (obj.has("error")) {
                out.text = "ERROR:\n${obj.optString("error")}"
                outFormats.text = json.take(4000)
                streams = emptyList(); captions = emptyList()
                bindSpinners(qualitySpinner, captionSpinner)
                btnPlay.isEnabled = false
                return
            }
            val sb = StringBuilder()
            sb.appendLine("Title: ${obj.optString("title")}")
            sb.appendLine("VideoId: ${obj.optString("videoId")}")
            sb.appendLine("Author: ${obj.optString("author")}")
            sb.appendLine("Duration: ${obj.optLong("durationSec")}s")
            sb.appendLine("Live: ${obj.optBoolean("isLive")}")
            val hls = obj.optString("hlsManifestUrl")
            val dash = obj.optString("dashManifestUrl")
            if (hls.isNotEmpty()) sb.appendLine("HLS: ${hls.take(140)}")
            if (dash.isNotEmpty()) sb.appendLine("DASH: ${dash.take(140)}")
            val arr = obj.optJSONArray("streams")
            val capArr = obj.optJSONArray("captions")
            val count = arr?.length() ?: 0
            sb.appendLine("Streams: $count  Captions: ${capArr?.length() ?: 0}")
            if (count == 0) sb.appendLine("(Không có stream URL trực tiếp. Có thể video bị hạn chế/YouTube thay đổi; nếu có HLS sẽ thêm vào danh sách phát.)")
            out.text = sb.toString()

            val list = StringBuilder()
            val parsed = mutableListOf<JSONObject>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val s = arr.optJSONObject(i) ?: continue
                    parsed.add(s)
                    val itag = s.optInt("itag")
                    val q = s.optString("qualityLabel").ifEmpty { s.optString("audioQuality") }
                    val mime = s.optString("mimeType")
                    val v = s.optBoolean("isVideo")
                    val a = s.optBoolean("isAudio")
                    val mux = s.optBoolean("isMuxed")
                    val br = s.optInt("bitrate")
                    val h = s.optInt("height")
                    val url = s.optString("url")
                    list.appendLine("#${i + 1} itag=$itag q=$q h=${h} br=$br mux=$mux v=$v a=$a")
                    list.appendLine("  mime=$mime")
                    list.appendLine("  url=${url.take(140)}")
                }
            }
            // Add HLS/DASH as fallback playable options when no direct streams
            if (hls.isNotEmpty()) {
                val s = JSONObject()
                s.put("itag", 0)
                s.put("url", hls)
                s.put("mimeType", "application/x-mpegURL")
                s.put("qualityLabel", "HLS manifest")
                s.put("isVideo", true)
                s.put("isAudio", true)
                s.put("isMuxed", true)
                s.put("isLive", obj.optBoolean("isLive"))
                parsed.add(0, s)
                list.appendLine("#HLS manifest")
                list.appendLine("  url=${hls.take(160)}")
            }
            if (dash.isNotEmpty()) {
                val s = JSONObject()
                s.put("itag", 0)
                s.put("url", dash)
                s.put("mimeType", "application/dash+xml")
                s.put("qualityLabel", "DASH manifest")
                s.put("isVideo", true)
                s.put("isAudio", true)
                s.put("isMuxed", true)
                s.put("isLive", obj.optBoolean("isLive"))
                parsed.add(if (hls.isNotEmpty()) 1 else 0, s)
                list.appendLine("#DASH manifest")
                list.appendLine("  url=${dash.take(160)}")
            }
            outFormats.text = list.toString().ifEmpty { json.take(4000) }
            streams = parsed

            val capParsed = mutableListOf<JSONObject>()
            if (capArr != null) {
                for (i in 0 until capArr.length()) {
                    val c = capArr.optJSONObject(i) ?: continue
                    capParsed.add(c)
                }
            }
            captions = capParsed
            bindSpinners(qualitySpinner, captionSpinner)
            btnPlay.isEnabled = parsed.any { it.optString("url").isNotEmpty() }
        } catch (e: Throwable) {
            out.text = "Parse error: ${e.message}"
            outFormats.text = json.take(4000)
            streams = emptyList(); captions = emptyList()
            bindSpinners(qualitySpinner, captionSpinner)
            btnPlay.isEnabled = false
        }
    }

    private fun bindSpinners(qualitySpinner: Spinner, captionSpinner: Spinner) {
        val qualityLabels = streams.map { s ->
            val q = s.optString("qualityLabel").ifEmpty { s.optString("audioQuality").ifEmpty { "audio" } }
            val mime = s.optString("mimeType").substringBefore(';')
            val type = when {
                s.optString("mimeType").contains("mpegURL") -> "HLS"
                s.optString("mimeType").contains("dash") -> "DASH"
                s.optBoolean("isMuxed") -> "muxed"
                s.optBoolean("isVideo") && !s.optBoolean("isAudio") -> "video-only"
                s.optBoolean("isAudio") && !s.optBoolean("isVideo") -> "audio-only"
                else -> "stream"
            }
            val h = s.optInt("height")
            val fps = s.optInt("fps")
            val extra = buildString {
                if (h > 0) append(" ${h}p")
                if (fps > 0) append(" ${fps}fps")
            }
            "$q [$type] $mime$extra itag=${s.optInt("itag")}" 
        }
        qualitySpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, qualityLabels.ifEmpty { listOf("No streams") })
        val preferred = streams.indexOfFirst { it.optBoolean("isMuxed") && it.optString("mimeType").contains("mp4") && it.optInt("itag") != 0 }
            .takeIf { it >= 0 } ?: streams.indexOfFirst { it.optBoolean("isMuxed") && it.optInt("itag") != 0 }
            .takeIf { it >= 0 } ?: streams.indexOfFirst { it.optString("mimeType").contains("mpegURL") }
            .takeIf { it >= 0 } ?: 0
        if (streams.isNotEmpty()) qualitySpinner.setSelection(preferred)

        val captionLabels = mutableListOf("No caption")
        captionLabels.addAll(captions.map { c ->
            val name = c.optString("name").ifEmpty { c.optString("languageCode") }
            val auto = if (c.optBoolean("isAuto")) " (auto)" else ""
            "$name$auto [${c.optString("languageCode")}]"
        })
        captionSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, captionLabels)
    }

    private fun playStream(stream: JSONObject, caption: JSONObject?, videoView: VideoView, out: TextView) {
        val url = stream.optString("url")
        val isVideo = stream.optBoolean("isVideo")
        val isAudioOnly = stream.optBoolean("isAudio") && !isVideo
        if (url.isEmpty()) {
            out.text = "No URL for selected stream (có thể video bị hạn chế/PO token)."
            return
        }
        try {
            stopAudioOnly()
            if (isAudioOnly) {
                videoView.stopPlayback()
                startAudioOnly(url, out)
            } else {
                // Dùng muxed/progressive stream để play trực tiếp (có cả audio+video)
                videoView.setVideoURI(Uri.parse(url))
                videoView.setOnPreparedListener { mp ->
                    mp.isLooping = false
                    if (caption != null) {
                        attachCaptionBestEffort(mp, caption, out)
                    }
                    mp.start()
                }
                videoView.setOnErrorListener { _, what, extra ->
                    out.text = "VideoView error what=$what extra=$extra\nGợi ý: chọn stream [muxed] mp4 (progressive). Stream video-only sẽ không có tiếng; audio-only chỉ phát âm thanh. HLS/DASH có thể không phát được trên mọi máy bằng VideoView."
                    true
                }
                videoView.start()
            }
            val note = when {
                stream.optString("mimeType").contains("mpegURL") -> " (HLS manifest)"
                stream.optString("mimeType").contains("dash") -> " (DASH manifest)"
                stream.optBoolean("isMuxed") -> " (muxed: có video + audio)"
                isAudioOnly -> " (audio-only)"
                isVideo && !stream.optBoolean("isAudio") -> " (video-only: KHÔNG có tiếng)"
                else -> ""
            }
            out.append("\n\nPlaying itag=${stream.optInt("itag")} ${stream.optString("qualityLabel")} mime=${stream.optString("mimeType")}$note")
            if (caption != null) {
                out.append("\nCaption: ${caption.optString("name")} [${caption.optString("languageCode")}]${if (caption.optBoolean("isAuto")) " (auto)" else ""}")
                out.append("\nCaption URL: ${ensureFmt(caption.optString("url"), "vtt").take(220)}")
            }
        } catch (t: Throwable) {
            out.text = "Play error: ${t.message}"
        }
    }

    private fun attachCaptionBestEffort(mp: MediaPlayer, caption: JSONObject, out: TextView) {
        val raw = caption.optString("url")
        if (raw.isBlank()) return
        val vttUrl = ensureFmt(raw, "vtt")
        executor.execute {
            try {
                val bytes = httpGetBytes(vttUrl, 1_500_000)
                if (bytes == null || bytes.isEmpty()) {
                    mainHandler.post { out.append("\n(Caption: không tải được VTT để gắn trực tiếp, dùng URL ở trên)") }
                    return@execute
                }
                val trackIndex = findTextTrackIndex(mp)
                if (trackIndex == null) {
                    mainHandler.post { out.append("\n(Caption tải được nhưng thiết bị/player không lộ text track để bật tự động)") }
                    return@execute
                }
                mainHandler.post {
                    try {
                        mp.selectTrack(trackIndex)
                        out.append("\n(Đã thử bật subtitle track #$trackIndex)")
                    } catch (t: Throwable) {
                        out.append("\n(Không bật được subtitle track: ${t.message})")
                    }
                }
            } catch (_: Throwable) { }
        }
    }

    private fun findTextTrackIndex(mp: MediaPlayer): Int? {
        return try {
            val tracks = mp.trackInfo ?: return null
            for (i in tracks.indices) {
                val t = tracks[i]
                if (t.trackType == android.media.MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT ||
                    t.trackType == android.media.MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_SUBTITLE) {
                    return i
                }
            }
            null
        } catch (_: Throwable) { null }
    }

    private fun httpGetBytes(urlStr: String, maxBytes: Int): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 10000
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }
            conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > maxBytes) break
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        } catch (_: Throwable) {
            null
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) {}
        }
    }

    private fun startAudioOnly(url: String, out: TextView) {
        try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).setUsage(AudioAttributes.USAGE_MEDIA).build())
            mp.setDataSource(url)
            mp.setOnPreparedListener { it.start() }
            mp.setOnErrorListener { _, what, extra -> out.append("\nAudio error $what/$extra"); true }
            mp.prepareAsync()
            audioPlayer = mp
            out.append("\nPlaying audio only...")
        } catch (t: Throwable) {
            out.append("\nAudio play error: ${t.message}")
        }
    }

    private fun stopAudioOnly() {
        try { audioPlayer?.stop() } catch (_: Throwable) {}
        try { audioPlayer?.release() } catch (_: Throwable) {}
        audioPlayer = null
    }

    private fun ensureFmt(url: String, fmt: String): String {
        if (url.isBlank()) return url
        return if (url.contains("fmt=")) url else "$url&fmt=$fmt"
    }

    override fun onDestroy() {
        stopAudioOnly()
        super.onDestroy()
    }
}
