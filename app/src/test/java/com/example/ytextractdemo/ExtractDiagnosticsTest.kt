package com.example.ytextractdemo

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtractDiagnosticsTest {
    private val sampleJson = """
    {
      "videoId": "dQw4w9WgXcQ",
      "title": "Rick Astley - Never Gonna Give You Up",
      "author": "Rick Astley",
      "durationSec": 212,
      "isLive": false,
      "hlsManifestUrl": "https://manifest.googlevideo.com/manifest/hls_playlist/playlist.m3u8",
      "dashManifestUrl": "https://manifest.googlevideo.com/manifest/dash/manifest.mpd",
      "streams": [
        {
          "itag": 18, "url": "https://rr1---sn.googlevideo.com/videoplayback?itag=18&cpn=ABCDEF1234567890",
          "mimeType": "video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"",
          "qualityLabel": "360p", "height": 360, "isVideo": true, "isAudio": true, "isMuxed": true,
          "initRange": {"start": "0", "end": "734"}, "indexRange": {"start": "735", "end": "1450"}
        },
        {
          "itag": 137, "url": "https://rr2---sn.googlevideo.com/videoplayback?itag=137&cpn=ABCDEF1234567890",
          "mimeType": "video/webm; codecs=\"vp9\"",
          "qualityLabel": "1080p", "height": 1080, "isVideo": true, "isAudio": false, "isMuxed": false,
          "initRange": {"start": "0", "end": "200"}
        },
        {
          "itag": 140, "url": "https://rr3---sn.googlevideo.com/videoplayback?itag=140",
          "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
          "audioQuality": "AUDIO_QUALITY_MEDIUM", "isVideo": false, "isAudio": true, "isMuxed": false
        }
      ],
      "captions": [
        {"languageCode": "en", "name": "English", "isAuto": false, "url": "https://www.youtube.com/api/timedtext?lang=en"},
        {"languageCode": "vi", "name": "Vietnamese", "kind": "asr", "isAuto": true, "url": "https://www.youtube.com/api/timedtext?lang=vi"}
      ]
    }
    """.trimIndent()

    @Test
    fun cpnDetectionRequiresQueryParam() {
        assertTrue(ExtractDiagnostics.hasCpn("https://googlevideo.com/videoplayback?itag=18&cpn=AbC1234567890123&n=xx"))
        assertTrue(ExtractDiagnostics.hasCpn("https://googlevideo.com/videoplayback?cpn=AbC1234567890123"))
        assertFalse(ExtractDiagnostics.hasCpn("https://googlevideo.com/videoplayback?itag=18"))
        assertFalse(ExtractDiagnostics.hasCpn("https://googlevideo.com/videoplayback?xcpn=AbC1234567890123"))
    }

    @Test
    fun summarizeCountsStreamsCpnRangesAndCaptions() {
        val s = ExtractDiagnostics.summarize(sampleJson)
        assertEquals("dQw4w9WgXcQ", s.videoId)
        assertEquals(3, s.streamCount)
        assertEquals(1, s.muxedCount)
        assertEquals(1, s.videoOnlyCount)
        assertEquals(1, s.audioOnlyCount)
        assertEquals(3, s.googleVideoCount)
        assertEquals(2, s.cpnCount)
        assertEquals(2, s.initRangeCount)
        assertEquals(1, s.indexRangeCount)
        assertEquals(2, s.captionCount)
        assertFalse(s.allGoogleVideoHaveCpn)
        assertTrue(s.report.contains("CẢNH BÁO: có URL googlevideo thiếu cpn"))
    }

    @Test
    fun summarizeAcceptsCoreOutputWhereEveryStreamHasCpn() {
        val obj = JSONObject(sampleJson)
        val arr = obj.getJSONArray("streams")
        arr.getJSONObject(2).put("url", "https://rr3---sn.googlevideo.com/videoplayback?itag=140&cpn=AbC1234567890123")
        val s = ExtractDiagnostics.summarize(obj.toString())
        assertEquals(3, s.cpnCount)
        assertTrue(s.allGoogleVideoHaveCpn)
        assertFalse(s.report.contains("CẢNH BÁO"))
    }

    @Test
    fun playableStreamsOrderAndPreferredSelection() {
        val obj = JSONObject(sampleJson)
        val streams = ExtractDiagnostics.playableStreams(obj)
        assertEquals(5, streams.size)
        assertEquals("HLS", ExtractDiagnostics.streamKind(streams[0]))
        assertEquals("DASH", ExtractDiagnostics.streamKind(streams[1]))
        assertEquals(18, streams[2].optInt("itag"))
        assertEquals(2, ExtractDiagnostics.preferredStreamIndex(streams))
        assertTrue(ExtractDiagnostics.streamLabel(streams[2]).contains("cpn✓"))
        assertFalse(ExtractDiagnostics.streamLabel(streams[4]).contains("cpn✓"))
        assertEquals(listOf("English [en]", "Vietnamese (auto) [vi]"),
            ExtractDiagnostics.captionLabels(listOf(
                obj.getJSONArray("captions").getJSONObject(0),
                obj.getJSONArray("captions").getJSONObject(1)
            )))
    }

    @Test
    fun probeMessagesHighlight206And403() {
        val ok = ExtractDiagnostics.formatProbe("Range 0-1023", 206, "bytes 0-1023/5000000", "1024", 42)
        assertTrue(ok.contains("206") && ok.contains("Range OK"))
        val forbidden = ExtractDiagnostics.formatProbe("Range 5MB", 403, null, "0", 100)
        assertTrue(forbidden.contains("403") && forbidden.contains("403 (URL hết hạn"))
    }
}
