package de.enigmawelt.tv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Derselbe Feed, den auch das Enigma2-Plugin liest. */
const val FEED_URL = "https://enigmawelt.de/feed/json"
const val USER_AGENT = "EnigmaweltTV/" + BuildConfig.VERSION_NAME

@Serializable
private data class JsonFeed(val items: List<JsonItem> = emptyList())

@Serializable
private data class JsonItem(
    val id: String,
    val url: String? = null,
    val title: String = "",
    @SerialName("content_text") val contentText: String? = null,
    @SerialName("date_published") val datePublished: String? = null,
    val image: String? = null,
    val tags: List<String> = emptyList(),
    @SerialName("_enigmawelt") val bunny: JsonBunny? = null,
)

@Serializable
private data class JsonBunny(
    @SerialName("bunny_id") val bunnyId: String? = null,
    val hls: String? = null,
    val mp4: Map<String, String> = emptyMap(),
    val length: Double? = null,
    val categories: List<String> = emptyList(),
    /** Kapitel wie im Beitrag: "00:26 Anregung zum Video" (optional, ältere Feeds haben keine). */
    val chapters: List<String> = emptyList(),
)

/** Ein abspielbares Video aus dem Feed. */
data class Video(
    val id: String,
    val title: String,
    val description: String,
    val image: String?,
    val date: String,
    val lengthSeconds: Int,
    val categories: List<String>,
    val tags: List<String>,
    val hls: String?,
    val mp4: Map<String, String>,
    val chapters: List<Chapter> = emptyList(),
) {
    /** HLS bevorzugt (passt die Qualität selbst an), sonst bestes MP4. */
    val streamUrl: String?
        get() = hls ?: listOf("1080p", "720p", "480p", "360p").firstNotNullOfOrNull { mp4[it] }
}

/** Kapitelmarke: Beginn in Millisekunden und Titel. */
data class Chapter(val startMs: Long, val title: String)

private val CHAPTER_LINE = Regex("""^\s*(?:(\d+):)?(\d{1,2}):(\d{2})\s*[-–:]?\s*(.*)$""")

/** "00:26 Anregung zum Video" / "1:02:03 Titel" → Kapitel, aufsteigend sortiert; Unlesbares wird übersprungen. */
fun parseChapters(lines: List<String>): List<Chapter> =
    lines.mapNotNull { line ->
        val m = CHAPTER_LINE.find(line) ?: return@mapNotNull null
        val (h, min, sec, title) = m.destructured
        val ms = ((h.toLongOrNull() ?: 0) * 3600 + min.toLong() * 60 + sec.toLong()) * 1000
        Chapter(ms, title.trim().ifEmpty { formatTime(ms) })
    }.sortedBy { it.startMs }

/** Index des Kapitels, in dem [positionMs] liegt (-1 vor dem ersten). */
fun List<Chapter>.indexAt(positionMs: Long): Int = indexOfLast { it.startMs <= positionMs }

object FeedRepository {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
        .build()

    /** Ergebnis: Videos und ob sie aus der gespeicherten Kopie stammen (kein Netz). */
    data class Result(val videos: List<Video>, val fromCache: Boolean)

    /**
     * Lädt den Feed. Klappt das, wird er als Kopie in [cacheDir] gespeichert.
     * Ohne Netz wird die letzte Kopie benutzt; gibt es keine, fliegt die Ausnahme weiter.
     */
    suspend fun load(cacheDir: File, url: String = FEED_URL): Result = withContext(Dispatchers.IO) {
        val cache = File(cacheDir, "feed.json")
        try {
            val request = Request.Builder().url(url).build()
            val body = http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                response.body.string()
            }
            val videos = parse(body)
            try { cache.writeText(body) } catch (_: IOException) { }
            Result(videos, fromCache = false)
        } catch (e: IOException) {
            if (!cache.exists()) throw e
            Result(parse(cache.readText()), fromCache = true)
        }
    }

    private fun parse(body: String): List<Video> =
        json.decodeFromString<JsonFeed>(body).items
            .mapNotNull { it.toVideo() }
            .sortedByDescending { it.date }

    private fun JsonItem.toVideo(): Video? {
        val b = bunny ?: return null          // Blog-Beiträge ohne Video
        if (b.hls == null && b.mp4.isEmpty()) return null
        return Video(
            id = b.bunnyId ?: id,
            // wie im Plugin: „ | Deutsch“ usw. abschneiden
            title = title.substringBefore(" | ").trim(),
            description = contentText.orEmpty().trim(),
            image = image,
            date = datePublished.orEmpty(),
            lengthSeconds = b.length?.toInt() ?: 0,
            categories = b.categories,
            tags = tags,
            hls = b.hls,
            mp4 = b.mp4,
            chapters = parseChapters(b.chapters),
        )
    }
}
