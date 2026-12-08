package com.example.data

import android.content.Context
import org.json.JSONArray

object PlaylistCatalogLoader {

    const val ASSET_FILE = "playlist_pure_marwadi_hindi_desi.json"
    const val ID_PREFIX = "desi370_"
    const val RESOLVE_URI_PREFIX = "resolve://"
    const val CATALOG_VERSION = 3

    // Anchor so the deduplicated Marwadi/Hindi/Desi songs appear cleanly in order
    private const val ORDER_ANCHOR_MS = 1_900_000_000_000L

    /**
     * Canonical normalized key for strict duplicate detection:
     * Strips parenthetical/bracket suffixes, normalizes punctuation and double vowels
     * (e.g. "Qafirana" == "Qaafirana", "Mann Ki Lagan (Unplugged)" == "Mann Ki Lagan",
     * "Genda Phool (Delhi-6)" == "Sasural Genda Phool").
     */
    fun canonicalTitleKey(title: String): String {
        val cleaned = title.lowercase()
            .replace(Regex("\\([^)]*\\)"), " ")
            .replace(Regex("\\[[^]]*]"), " ")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val aliasFixed = when (cleaned) {
            "sasural genda phool", "genda phool" -> "genda phool"
            else -> cleaned
        }
        return aliasFixed
            .replace("aa", "a")
            .replace("ee", "i")
            .replace("oo", "u")
            .replace(" ", "")
    }

    fun loadSongs(context: Context): List<SongEntity> {
        return try {
            val raw = context.assets.open(ASSET_FILE).bufferedReader().use { it.readText() }
            val array = JSONArray(raw)

            data class RawEntry(
                val numId: Int,
                val title: String,
                val artist: String,
                val category: String,
                val hasSuffix: Boolean,
                val key: String
            )

            val entries = ArrayList<RawEntry>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val numId = obj.optInt("id", i + 1)
                val title = obj.optString("title").trim()
                val artist = obj.optString("artist").trim()
                val category = obj.optString("category").trim().ifBlank { "Romantic" }
                if (title.isEmpty()) continue
                val key = canonicalTitleKey(title)
                if (key.isEmpty()) continue
                entries.add(
                    RawEntry(
                        numId = numId,
                        title = title,
                        artist = artist.ifBlank { "Desi Artist" },
                        category = category,
                        hasSuffix = title.contains("(") || title.contains("["),
                        key = key
                    )
                )
            }

            // Strictly deduplicate by canonical title key; prefer clean original titles over parenthetical variants
            val bestByKey = LinkedHashMap<String, RawEntry>(entries.size)
            for (entry in entries) {
                val existing = bestByKey[entry.key]
                if (existing == null) {
                    bestByKey[entry.key] = entry
                } else if (existing.hasSuffix && !entry.hasSuffix) {
                    bestByKey[entry.key] = entry
                }
            }

            // Preserve original catalog order
            val deduped = bestByKey.values.sortedBy { it.numId }
            val result = ArrayList<SongEntity>(deduped.size)
            deduped.forEachIndexed { idx, item ->
                val fallbackArt = when {
                    item.title.contains("Sahiba", ignoreCase = true) -> "sahiba"
                    item.title.contains("Humsafar", ignoreCase = true) -> "humsafar"
                    item.title.contains("Dhun", ignoreCase = true) -> "dhun"
                    item.category.equals("Indie Acoustic", ignoreCase = true) -> "dhun"
                    item.category.equals("Sad", ignoreCase = true) -> "mehfil"
                    item.category.equals("Happy", ignoreCase = true) -> "humsafar"
                    else -> listOf("sahiba", "humsafar", "dhun", "mehfil")[idx % 4]
                }

                val accent = when (item.category) {
                    "Romantic" -> 0xFFE58A9BL
                    "Indie Acoustic" -> 0xFF6BC4B8L
                    "Sad" -> 0xFFD9A7EBL
                    "Happy" -> 0xFFF4B860L
                    else -> 0xFFF4B860L
                }

                result.add(
                    SongEntity(
                        id = "$ID_PREFIX${item.numId}",
                        title = item.title,
                        artist = item.artist,
                        album = "${item.category} • Marwadi & Desi",
                        mood = item.category,
                        durationSec = 210, // Updated to actual full duration once resolved
                        artworkKey = fallbackArt,
                        synthPresetId = 0,
                        localUri = "$RESOLVE_URI_PREFIX${item.numId}",
                        isFavorite = false,
                        isPrivate = false,
                        accentHex = accent,
                        description = "Marwadi & Hindi Desi • ${item.category}",
                        addedAt = ORDER_ANCHOR_MS - (item.numId * 1000L)
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }
}
