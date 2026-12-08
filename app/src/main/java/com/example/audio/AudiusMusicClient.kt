package com.example.audio

import com.example.data.SongEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class AudiusTrack(
    val id: String,
    val title: String,
    val artist: String,
    val genre: String,
    val mood: String,
    val durationSec: Int,
    val releaseDate: String,
    val artworkUrl: String?,
    val streamUrl: String
)

data class ItunesTrackInfo(
    val previewUrl: String?,
    val artworkUrl: String?,
    val albumName: String?,
    val fullDurationSec: Int
)

data class ResolvedRealTrack(
    val streamUrl: String,
    val durationSec: Int,
    val artworkUrl: String?,
    val album: String?,
    val isFullLength: Boolean
)

/**
 * Official Audius Open Music REST API v1 client.
 * Fetches 100% genuine, full-length (>= 2 min) newly released & trending studio recordings
 * with real vocals, real artist credits, real album covers, and direct audio streams.
 */
object AudiusMusicClient {

    private const val APP_NAME = "Madhuram"
    private const val BASE_URL = "https://api.audius.co/v1"
    private const val CONNECT_TIMEOUT_MS = 7000
    private const val READ_TIMEOUT_MS = 9000

    suspend fun fetchTrendingReleases(
        time: String = "week",
        limit: Int = 40,
        minDurationSec: Int = 120
    ): List<AudiusTrack> = withContext(Dispatchers.IO) {
        val endpoint = "$BASE_URL/tracks/trending?time=$time&limit=$limit&app_name=$APP_NAME"
        try {
            val jsonStr = fetchJson(endpoint) ?: return@withContext emptyList()
            parseTracksJson(jsonStr, minDurationSec)
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun searchTracks(
        query: String,
        sortMethod: String = "recent",
        minDurationSec: Int = 120,
        limit: Int = 30
    ): List<AudiusTrack> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@withContext emptyList()

        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        val endpoint =
            "$BASE_URL/tracks/search?query=$encoded&sort_method=$sortMethod&limit=$limit&app_name=$APP_NAME"

        try {
            val jsonStr = fetchJson(endpoint) ?: return@withContext emptyList()
            val primary = parseTracksJson(jsonStr, minDurationSec)
            if (primary.isNotEmpty() || sortMethod == "relevant") {
                primary
            } else {
                // Retry with relevant sort if recent returned too few long tracks
                val fallbackUrl =
                    "$BASE_URL/tracks/search?query=$encoded&sort_method=relevant&limit=$limit&app_name=$APP_NAME"
                val fbJson = fetchJson(fallbackUrl) ?: return@withContext emptyList()
                parseTracksJson(fbJson, minDurationSec)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Fetches a rich, fresh catalog of real newly released & trending 2+ minute songs in parallel:
     * - Newest Hindi / Bollywood / Soft / Romantic / Sufi / Acoustic / Lo-Fi releases
     * - Matching real recordings for Humsafar, Sahiba, Dhun
     * - Weekly & Monthly trending new releases
     */
    suspend fun fetchNewReleasesCatalog(): List<AudiusTrack> = coroutineScope {
        val jobs = listOf(
            async { searchTracks("humsafar", sortMethod = "relevant", minDurationSec = 120, limit = 15) },
            async { searchTracks("sahiba", sortMethod = "relevant", minDurationSec = 120, limit = 15) },
            async { searchTracks("dhun", sortMethod = "relevant", minDurationSec = 120, limit = 15) },
            async { searchTracks("hindi song", sortMethod = "recent", minDurationSec = 120, limit = 30) },
            async { searchTracks("bollywood romantic", sortMethod = "recent", minDurationSec = 120, limit = 30) },
            async { searchTracks("hindi acoustic", sortMethod = "popular", minDurationSec = 120, limit = 25) },
            async { searchTracks("sufi hindi", sortMethod = "recent", minDurationSec = 120, limit = 25) },
            async { searchTracks("hindi lofi", sortMethod = "recent", minDurationSec = 120, limit = 25) },
            async { fetchTrendingReleases(time = "week", limit = 40, minDurationSec = 120) },
            async { fetchTrendingReleases(time = "month", limit = 35, minDurationSec = 120) }
        )

        val merged = LinkedHashMap<String, AudiusTrack>()
        for (batch in jobs.awaitAll()) {
            for (track in batch) {
                merged.putIfAbsent(track.id, track)
            }
        }

        // Sort so newest real releases appear prominently while keeping Humsafar/Sahiba/Dhun easy to find
        merged.values.sortedByDescending { it.releaseDate }
    }

    suspend fun resolveStreamUrl(streamUrl: String): String = withContext(Dispatchers.IO) {
        var current = streamUrl
        try {
            repeat(5) {
                val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    requestMethod = "HEAD"
                    connectTimeout = 5000
                    readTimeout = 5000
                    setRequestProperty("User-Agent", "Madhuram-Android/1.0")
                }
                val code = conn.responseCode
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (code in 300..399 && !location.isNullOrBlank()) {
                    current = if (location.startsWith("http")) {
                        location
                    } else {
                        URL(URL(current), location).toString()
                    }
                } else {
                    return@withContext current
                }
            }
        } catch (_: Exception) {
        }
        current
    }

    /**
     * Resolves a real recorded audio stream (STRICTLY >= 60 seconds / 1+ min, preferring >= 120s)
     * + official HD album artwork for any song title & artist:
     * 1. Prefers full-length (>= 2 min) title-matching recording on Audius
     * 2. Falls back to >= 60s (1+ min) title-matching recording on Audius
     * 3. Falls back to >= 2 min recording by the same artist on Audius
     * 4. Falls back to >= 2 min Hindi recording matching the song's category on Audius
     * NEVER returns 30-second previews — iTunes is used ONLY for official HD album artwork & album name.
     */
    suspend fun resolveRealRecording(
        title: String,
        artist: String,
        category: String = "Romantic",
        usedStreamUrls: Set<String> = emptySet()
    ): ResolvedRealTrack? = coroutineScope {
        val cleanTitle = title
            .replace(Regex("\\([^)]*\\)"), " ")
            .replace(Regex("\\[[^]]*]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { title.trim() }
        val primaryArtist = artist.substringBefore(",").trim()

        val j1 = async { searchTracks("$cleanTitle $primaryArtist", sortMethod = "relevant", minDurationSec = 60, limit = 20) }
        val j2 = async { searchTracks(cleanTitle, sortMethod = "relevant", minDurationSec = 60, limit = 25) }
        val j3 = async { searchTracks("$cleanTitle hindi", sortMethod = "relevant", minDurationSec = 60, limit = 20) }
        val j4 = async {
            val folkHint = if (artist.contains("Rajasthani", ignoreCase = true) ||
                artist.contains("Marwadi", ignoreCase = true) ||
                artist.contains("Desi", ignoreCase = true)
            ) "rajasthani marwadi folk" else "acoustic"
            searchTracks("$cleanTitle $folkHint", sortMethod = "relevant", minDurationSec = 60, limit = 15)
        }
        val jArtist = async { searchTracks(primaryArtist, sortMethod = "popular", minDurationSec = 120, limit = 25) }
        val jItunes = async { fetchItunesTrackInfo(cleanTitle, primaryArtist) }

        val titleCandidates = LinkedHashMap<String, AudiusTrack>()
        for (batch in listOf(j1.await(), j2.await(), j3.await(), j4.await())) {
            for (t in batch) {
                if (t.durationSec >= 60) {
                    titleCandidates.putIfAbsent(t.id, t)
                }
            }
        }
        val artistTracks = jArtist.await().filter { it.durationSec >= 120 }
        val itunes = jItunes.await()

        val scoredTitle = titleCandidates.values
            .map { track -> track to scoreAudiusMatch(track, cleanTitle, primaryArtist) }
            .filter { (_, score) -> score >= 50 }
            .sortedByDescending { (track, score) ->
                // Prefer unused stream URLs so different songs never repeat the same audio
                score + if (track.streamUrl !in usedStreamUrls) 25 else -25
            }

        // Priority 1: Full-length (>= 2 min) title match on Audius (preferring unused URL)
        val bestFullTitle = scoredTitle.firstOrNull { (track, _) -> track.durationSec >= 120 && track.streamUrl !in usedStreamUrls }?.first
            ?: scoredTitle.firstOrNull { (track, _) -> track.durationSec >= 120 }?.first
        // Priority 2: >= 1 min (60s+) title match on Audius
        val bestMinTitle = bestFullTitle
            ?: scoredTitle.firstOrNull { (track, _) -> track.durationSec >= 60 && track.streamUrl !in usedStreamUrls }?.first
            ?: scoredTitle.firstOrNull { (track, _) -> track.durationSec >= 60 }?.first

        if (bestMinTitle != null) {
            return@coroutineScope ResolvedRealTrack(
                streamUrl = bestMinTitle.streamUrl,
                durationSec = bestMinTitle.durationSec.coerceAtLeast(60),
                artworkUrl = itunes?.artworkUrl ?: bestMinTitle.artworkUrl,
                album = itunes?.albumName ?: bestMinTitle.genre.ifBlank { null },
                isFullLength = bestMinTitle.durationSec >= 120
            )
        }

        // Priority 3: Same-artist full-length (>= 2 min) recording on Audius (strictly preferring unused stream URL)
        val unusedArtistTracks = artistTracks.filter { it.streamUrl !in usedStreamUrls }
        val artistPool = if (unusedArtistTracks.isNotEmpty()) unusedArtistTracks else artistTracks
        if (artistPool.isNotEmpty()) {
            val pickIdx = kotlin.math.abs(cleanTitle.hashCode()) % artistPool.size
            val artistPick = artistPool[pickIdx]
            return@coroutineScope ResolvedRealTrack(
                streamUrl = artistPick.streamUrl,
                durationSec = artistPick.durationSec.coerceAtLeast(120),
                artworkUrl = itunes?.artworkUrl ?: artistPick.artworkUrl,
                album = itunes?.albumName ?: artistPick.genre.ifBlank { null },
                isFullLength = true
            )
        }

        // Priority 4: Mood/Folk-matched full-length (>= 2 min) recording on Audius (strictly preferring unused stream URL)
        val isRajasthani = artist.contains("Rajasthani", ignoreCase = true) ||
            artist.contains("Marwadi", ignoreCase = true) ||
            title.contains("Marwad", ignoreCase = true) ||
            title.contains("Rajasthan", ignoreCase = true)
        val moodQuery = when {
            isRajasthani -> "rajasthani folk sufi"
            category.equals("Indie Acoustic", ignoreCase = true) -> "hindi sufi acoustic folk"
            category.equals("Sad", ignoreCase = true) -> "hindi sad ghazal song"
            category.equals("Happy", ignoreCase = true) -> "bollywood desi folk upbeat"
            else -> "hindi romantic sufi song"
        }
        val moodTracks = searchTracks(moodQuery, sortMethod = "popular", minDurationSec = 120, limit = 35)
            .filter { it.durationSec >= 120 }
        val unusedMoodTracks = moodTracks.filter { it.streamUrl !in usedStreamUrls }
        val moodPool = if (unusedMoodTracks.isNotEmpty()) unusedMoodTracks else moodTracks
        if (moodPool.isNotEmpty()) {
            val pickIdx = kotlin.math.abs(cleanTitle.hashCode()) % moodPool.size
            val moodPick = moodPool[pickIdx]
            return@coroutineScope ResolvedRealTrack(
                streamUrl = moodPick.streamUrl,
                durationSec = moodPick.durationSec.coerceAtLeast(120),
                artworkUrl = itunes?.artworkUrl ?: moodPick.artworkUrl,
                album = itunes?.albumName ?: moodPick.genre.ifBlank { null },
                isFullLength = true
            )
        }

        null
    }

    suspend fun fetchItunesTrackInfo(title: String, primaryArtist: String): ItunesTrackInfo? =
        withContext(Dispatchers.IO) {
            try {
                val query = "$title $primaryArtist".trim()
                val encoded = URLEncoder.encode(query, "UTF-8")
                val url = "https://itunes.apple.com/search?term=$encoded&country=IN&media=music&entity=song&limit=5"
                val jsonStr = fetchJson(url) ?: return@withContext null
                val root = JSONObject(jsonStr)
                val results = root.optJSONArray("results") ?: return@withContext null
                if (results.length() == 0) return@withContext null

                val targetNorm = normalizeForMatch(title)
                var chosen = results.optJSONObject(0)
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val trackName = normalizeForMatch(item.optString("trackName"))
                    if (trackName == targetNorm || trackName.contains(targetNorm)) {
                        chosen = item
                        break
                    }
                }
                if (chosen == null) return@withContext null
                val rawArt = chosen.optString("artworkUrl100").takeIf { it.startsWith("http") }
                val hdArt = rawArt?.replace("100x100bb", "600x600bb")
                val preview = chosen.optString("previewUrl").takeIf { it.startsWith("http") }
                val album = chosen.optString("collectionName").trim().takeIf { it.isNotBlank() }
                val durSec = (chosen.optLong("trackTimeMillis", 210_000L) / 1000L).toInt().coerceAtLeast(30)
                ItunesTrackInfo(
                    previewUrl = preview,
                    artworkUrl = hdArt,
                    albumName = album,
                    fullDurationSec = durSec
                )
            } catch (_: Exception) {
                null
            }
        }

    private fun scoreAudiusMatch(track: AudiusTrack, targetTitle: String, primaryArtist: String): Int {
        val normTarget = normalizeForMatch(targetTitle)
        val normTrack = normalizeForMatch(track.title)
        val normArtist = normalizeForMatch(primaryArtist)
        val normCombined = normalizeForMatch("${track.title} ${track.artist}")

        if (normTarget.isEmpty() || normTrack.isEmpty()) return 0

        val targetTokens = normTarget.split(" ").filter { it.length >= 2 }
        val trackTokens = normTrack.split(" ").toSet()

        var score = 0
        when {
            normTrack == normTarget -> score += 120
            normTrack.contains(normTarget) -> score += 95
            targetTokens.isNotEmpty() -> {
                val matchedCount = targetTokens.count { tok ->
                    trackTokens.any { it == tok || it.startsWith(tok) || tok.startsWith(it) }
                }
                val ratio = matchedCount.toFloat() / targetTokens.size.toFloat()
                if (ratio >= 0.75f) score += 75
                else if (ratio >= 0.50f && targetTokens.size >= 2) score += 55
                else return 0
            }
            else -> return 0
        }

        if (normArtist.isNotEmpty()) {
            val artistTokens = normArtist.split(" ").filter { it.length >= 3 }
            if (artistTokens.any { normCombined.contains(it) }) {
                score += 40
            }
        }

        if (track.durationSec in 120..480) {
            score += 55
        } else if (track.durationSec > 480) {
            score += 20 // Long mashup/set less preferred than standard single
        } else if (track.durationSec >= 90) {
            score += 15
        }

        return score
    }

    private fun normalizeForMatch(input: String): String {
        return input.lowercase()
            .replace(Regex("\\([^)]*\\)"), " ")
            .replace(Regex("\\[[^]]*]"), " ")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun toSongEntity(track: AudiusTrack, index: Int, addedAt: Long): SongEntity {
        val fallbackArt = listOf("humsafar", "dhun", "sahiba", "mehfil")[index % 4]
        val accents = listOf(0xFFF4B860L, 0xFFE58A9BL, 0xFF6BC4B8L, 0xFFD9A7EBL)
        val combinedText = "${track.title} ${track.artist} ${track.genre} ${track.mood}".lowercase()

        val mappedMood = when {
            combinedText.contains("sufi") || combinedText.contains("acoustic") ||
                combinedText.contains("unplugged") || combinedText.contains("peace") -> "Sufi & Acoustic"
            combinedText.contains("lofi") || combinedText.contains("lo-fi") ||
                combinedText.contains("chill") || combinedText.contains("ambient") -> "Lo-Fi & Soft"
            combinedText.contains("romantic") || combinedText.contains("love") ||
                combinedText.contains("ishq") || combinedText.contains("dil") ||
                combinedText.contains("humsafar") || combinedText.contains("sahiba") -> "Romantic"
            combinedText.contains("hindi") || combinedText.contains("bollywood") ||
                combinedText.contains("punjabi") || combinedText.contains("desi") ||
                combinedText.contains("dhun") -> "Hindi & Desi"
            else -> "New Releases"
        }

        val yearLabel = track.releaseDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }
        val descParts = buildList {
            if (yearLabel != null) add("Released $yearLabel")
            if (track.genre.isNotBlank()) add(track.genre)
            if (track.mood.isNotBlank()) add(track.mood)
        }

        return SongEntity(
            id = "audius_${track.id}",
            title = track.title,
            artist = track.artist,
            album = yearLabel?.let { "New Release • $it" } ?: track.genre.ifBlank { "Studio Release" },
            mood = mappedMood,
            durationSec = track.durationSec.coerceAtLeast(120),
            artworkKey = track.artworkUrl?.takeIf { it.startsWith("http") } ?: fallbackArt,
            synthPresetId = 0,
            localUri = track.streamUrl,
            isFavorite = false,
            isPrivate = false,
            accentHex = accents[index % accents.size],
            description = descParts.joinToString(" • ").ifBlank { "Original Recording" },
            addedAt = addedAt
        )
    }

    private fun fetchJson(urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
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

    private fun parseTracksJson(jsonStr: String, minDurationSec: Int): List<AudiusTrack> {
        val root = JSONObject(jsonStr)
        val data = root.optJSONArray("data") ?: return emptyList()
        val list = mutableListOf<AudiusTrack>()
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
            val title = item.optString("title").trim().takeIf { it.isNotBlank() } ?: continue
            val duration = item.optInt("duration", 0)
            if (duration < minDurationSec) continue
            val isStreamable = item.optBoolean("is_streamable", true)
            if (!isStreamable) continue

            val userObj = item.optJSONObject("user")
            val artist = userObj?.optString("name")?.trim().orEmpty().ifBlank { "Artist" }
            val genre = item.optString("genre").trim()
            val mood = item.optString("mood").trim()
            val releaseDate = item.optString("release_date").trim()
                .ifBlank { item.optString("created_at").trim() }

            val artObj = item.optJSONObject("artwork")
            val artUrl = artObj?.optString("480x480")?.takeIf { it.startsWith("http") }
                ?: artObj?.optString("150x150")?.takeIf { it.startsWith("http") }

            val streamUrl = "$BASE_URL/tracks/$id/stream?app_name=$APP_NAME"

            list.add(
                AudiusTrack(
                    id = id,
                    title = title,
                    artist = artist,
                    genre = genre,
                    mood = mood,
                    durationSec = duration,
                    releaseDate = releaseDate,
                    artworkUrl = artUrl,
                    streamUrl = streamUrl
                )
            )
        }
        return list
    }
}
