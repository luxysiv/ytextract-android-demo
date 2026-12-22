package com.example.ytextractdemo

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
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
import android.widget.Toast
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
    private var rawJson: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val input = findViewById<EditText>(R.id.inputUrl)
        val btn = findViewById<Button>(R.id.btnExtract)
        val btnPlay = findViewById<Button>(R.id.btnPlay)
        val btnTestStream = findViewById<Button>(R.id.btnTestStream)
        val btnCopyJson = findViewById<Button>(R.id.btnCopyJson)
        val out = findViewById<TextView>(R.id.output)
        val outFormats = findViewById<TextView>(R.id.formats)
        val outRawJson = findViewById<TextView>(R.id.rawJson)
        val videoView = findViewById<VideoView>(R.id.videoView)
        val qualitySpinner = findViewById<Spinner>(R.id.qualitySpinner)
        val captionSpinner = findViewById<Spinner>(R.id.captionSpinner)

        input.setText("https://www.youtube.com/watch?v=dQw4w9WgXcQ")

        YtNative.loadError?.let { err ->
            out.text = "KHÔNG NẠP ĐƯỢC .so:\n$err\n\nKiểm tra APK có libytextract.so cho ABI của thiết bị không."
        }

        btn.setOnClickListener {
            val url = input.text.toString().trim()
            if (url.isEmpty()) return@setOnClickListener
            btn.isEnabled = false
            btnPlay.isEnabled = false
            btnTestStream.isEnabled = false
            btnCopyJson.isEnabled = false
            out.text = "Extracting..."
            outFormats.text = ""
            outRawJson.text = ""
            rawJson = ""
            val t0 = System.currentTimeMillis()
            executor.execute {
                val result = if (YtNative.loadError != null) {
                    "{\"error\":\"load: ${YtNative.loadError}\"}"
                } else {
                    try {
                        YtNative.extract(url)
                    } catch (t: Throwable) {
                        "{\"error\":\"${t.javaClass.simpleName}: ${t.message}\"}"
                    }
                }
                val elapsed = System.currentTimeMillis() - t0
                mainHandler.post {
                    handleExtractResult(result, elapsed, out, outFormats, outRawJson,
                        qualitySpinner, captionSpinner, btnPlay, btnTestStream, btnCopyJson)
                    btn.isEnabled = true
                }
            }
        }

        qualitySpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedStream = streams.getOrNull(position)
                btnTestStream.isEnabled = selectedStream?.optString("url")?.isNotEmpty() == true
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {
                selectedStream = null
                btnTestStream.isEnabled = false
            }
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

        btnTestStream.setOnClickListener {
            val stream = selectedStream ?: return@setOnClickListener
            val target = stream.optString("url")
            out.append("\n\nĐang kiểm tra Range / cpn...")
            btnTestStream.isEnabled = false
            executor.execute {
                val report = try {
                    StreamProbe.check(target)
                } catch (t: Throwable) {
                    "Probe error: ${t.javaClass.simpleName}: ${t.message}"
                }
                mainHandler.post {
                    out.append("\n\n$report")
                    btnTestStream.isEnabled = true
                }
            }
        }

        btnCopyJson.setOnClickListener {
            if (rawJson.isEmpty()) return@setOnClickListener
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("ytextract json", rawJson))
            Toast.makeText(this, "Đã copy JSON", Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleExtractResult(
        json: String,
        elapsedMs: Long,
        out: TextView,
        outFormats: TextView,
        outRawJson: TextView,
        qualitySpinner: Spinner,
        captionSpinner: Spinner,
        btnPlay: Button,
        btnTestStream: Button,
        btnCopyJson: Button
    ) {
        rawJson = json
        outRawJson.text = json
        btnCopyJson.isEnabled = true
        try {
            val obj = JSONObject(json)
            if (obj.has("error")) {
                out.text = "ERROR (${elapsedMs}ms):\n${obj.optString("error")}"
                outFormats.text = json.take(4000)
                streams = emptyList(); captions = emptyList()
                bindSpinners(qualitySpinner, captionSpinner)
                btnPlay.isEnabled = false
                btnTestStream.isEnabled = false
                return
            }
            val summary = ExtractDiagnostics.summarize(json)
            out.text = "Extracted in ${elapsedMs}ms\n" + summary.report

            val list = StringBuilder()
            val parsed = ExtractDiagnostics.playableStreams(obj)
            for ((i, s) in parsed.withIndex()) {
                list.appendLine("#${i + 1} ${ExtractDiagnostics.streamLabel(s)}")
                list.appendLine("  mime=${s.optString("mimeType")}")
                list.appendLine("  url=${s.optString("url").take(160)}")
            }
            outFormats.text = list.toString().ifEmpty { json.take(4000) }
            streams = parsed

            captions = obj.optJSONArray("captions")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            } ?: emptyList()
            bindSpinners(qualitySpinner, captionSpinner)
            val playable = parsed.any { it.optString("url").isNotEmpty() }
            btnPlay.isEnabled = playable
            btnTestStream.isEnabled = playable
        } catch (e: Throwable) {
            out.text = "Parse error (${elapsedMs}ms): ${e.message}"
            outFormats.text = json.take(4000)
            streams = emptyList(); captions = emptyList()
            bindSpinners(qualitySpinner, captionSpinner)
            btnPlay.isEnabled = false
            btnTestStream.isEnabled = false
        }
    }

    private fun bindSpinners(qualitySpinner: Spinner, captionSpinner: Spinner) {
        val qualityLabels = streams.map { ExtractDiagnostics.streamLabel(it) }
        qualitySpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            qualityLabels.ifEmpty { listOf("No streams") })
        if (streams.isNotEmpty()) {
            qualitySpinner.setSelection(ExtractDiagnostics.preferredStreamIndex(streams))
        }

        val captionLabels = mutableListOf("No caption")
        captionLabels.addAll(ExtractDiagnostics.captionLabels(captions))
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
        executor.shutdownNow()
        super.onDestroy()
    }
}
