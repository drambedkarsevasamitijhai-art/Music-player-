package com.example.audio

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

enum class EqPreset(val label: String, val bandLevelsMb: ShortArray) {
    NORMAL("Normal", shortArrayOf(0, 0, 0, 0, 0)),
    SOFT_VOCAL("Soft Vocal", shortArrayOf(-80, 140, 360, 260, 80)),
    BASS_BOOST("Bass Boost", shortArrayOf(520, 320, 40, 100, 160)),
    ACOUSTIC("Acoustic", shortArrayOf(140, 200, 120, 260, 220)),
    LOFI_WARM("Lo-Fi Warm", shortArrayOf(280, 160, -40, -220, -360)),
    NIGHT_CHILL("Night Chill", shortArrayOf(180, 120, 20, -140, -240))
}

data class AudioEffectsState(
    val eqPreset: EqPreset = EqPreset.NORMAL,
    val bassBoostStrength: Float = 0f,
    val playbackSpeed: Float = 1.0f,
    val slowedChillMode: Boolean = false,
    val crossfadeSec: Int = 3,
    val isCrossfading: Boolean = false,
    val sleepTimerRemainingSec: Int = 0,
    val sleepEndOfSong: Boolean = false
) {
    val effectiveSpeed: Float get() = if (slowedChillMode) 0.85f else playbackSpeed.coerceIn(0.75f, 1.50f)
    val effectivePitch: Float get() = if (slowedChillMode) 0.92f else 1.0f
    val hasActiveSleepTimer: Boolean get() = sleepTimerRemainingSec > 0 || sleepEndOfSong
    val hasActiveSoundFx: Boolean get() = eqPreset != EqPreset.NORMAL || bassBoostStrength > 0.02f || slowedChillMode || playbackSpeed != 1.0f || crossfadeSec > 0
}

data class LyricLine(
    val timeMs: Long,
    val text: String
)

data class SongLyrics(
    val syncedLines: List<LyricLine>,
    val plainLyrics: String?
)

/**
 * Open LRCLIB lyrics client (no API key required) with local offline caching in filesDir/offline_lyrics/.
 */
object LyricsClient {

    private val lrcRegex = Regex("\\[(\\d{1,2}):(\\d{2})(?:\\.(\\d{1,3}))?]\\s*(.*)")

    suspend fun fetchAndCacheLyrics(
        context: Context,
        songId: String,
        title: String,
        artist: String,
        offlineOnly: Boolean = false
    ): SongLyrics? = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "offline_lyrics").apply { mkdirs() }
        val safeId = songId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val cacheFile = File(dir, "$safeId.json")

        // 1. Try local offline cache first
        if (cacheFile.exists()) {
            val cached = runCatching { parseLyricsObj(JSONObject(cacheFile.readText())) }.getOrNull()
            if (cached != null) return@withContext cached
        }

        if (offlineOnly) return@withContext null

        // 2. Fetch from LRCLIB online & persist locally for future offline use
        val cleanTitle = title.replace(Regex("\\([^)]*\\)"), "").trim()
        val primaryArtist = artist.substringBefore(",").trim()

        val rawObj = fetchGetRaw(cleanTitle, primaryArtist)
            ?: fetchSearchRaw("$cleanTitle $primaryArtist")
            ?: fetchSearchRaw(cleanTitle)
            ?: return@withContext null

        val parsed = parseLyricsObj(rawObj) ?: return@withContext null
        runCatching { cacheFile.writeText(rawObj.toString()) }
        parsed
    }

    suspend fun fetchLyrics(title: String, artist: String): SongLyrics? = withContext(Dispatchers.IO) {
        val cleanTitle = title.replace(Regex("\\([^)]*\\)"), "").trim()
        val primaryArtist = artist.substringBefore(",").trim()

        val rawObj = fetchGetRaw(cleanTitle, primaryArtist)
            ?: fetchSearchRaw("$cleanTitle $primaryArtist")
            ?: fetchSearchRaw(cleanTitle)
            ?: return@withContext null
        parseLyricsObj(rawObj)
    }

    private fun fetchGetRaw(track: String, artist: String): JSONObject? {
        return try {
            val t = URLEncoder.encode(track, "UTF-8")
            val a = URLEncoder.encode(artist, "UTF-8")
            val jsonStr = httpGet("https://lrclib.net/api/get?track_name=$t&artist_name=$a") ?: return null
            JSONObject(jsonStr)
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchSearchRaw(query: String): JSONObject? {
        return try {
            val q = URLEncoder.encode(query.trim(), "UTF-8")
            val jsonStr = httpGet("https://lrclib.net/api/search?q=$q") ?: return null
            val arr = JSONArray(jsonStr)
            if (arr.length() == 0) return null
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val synced = obj.optString("syncedLyrics").trim()
                if (synced.isNotEmpty() && synced != "null") {
                    return obj
                }
            }
            arr.optJSONObject(0)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseLyricsObj(obj: JSONObject): SongLyrics? {
        val syncedRaw = obj.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
        val plainRaw = obj.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
        val syncedLines = if (syncedRaw != null) parseLrc(syncedRaw) else emptyList()
        if (syncedLines.isEmpty() && plainRaw.isNullOrBlank()) return null
        return SongLyrics(syncedLines = syncedLines, plainLyrics = plainRaw)
    }

    private fun parseLrc(raw: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()
        raw.lineSequence().forEach { line ->
            val match = lrcRegex.find(line.trim()) ?: return@forEach
            val mins = match.groupValues[1].toLongOrNull() ?: return@forEach
            val secs = match.groupValues[2].toLongOrNull() ?: return@forEach
            val fracStr = match.groupValues[3]
            val millis = when (fracStr.length) {
                1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                3 -> fracStr.toLongOrNull() ?: 0L
                else -> 0L
            }
            val text = match.groupValues[4].trim()
            if (text.isNotEmpty()) {
                lines.add(LyricLine(timeMs = (mins * 60_000L) + (secs * 1000L) + millis, text = text))
            }
        }
        return lines.sortedBy { it.timeMs }
    }

    private fun httpGet(urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6000
            readTimeout = 7000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Madhuram-Android/1.0")
        }
        return try {
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        } finally {
            conn.disconnect()
        }
    }
}
