package de.enigmawelt.tv

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.core.content.edit
import androidx.tvprovider.media.tv.PreviewChannel
import androidx.tvprovider.media.tv.PreviewChannelHelper
import androidx.tvprovider.media.tv.PreviewProgram
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Startbildschirm von Android TV:
 * - eigene Reihe „Neue Folgen“ (Preview-Channel) mit den 20 neuesten Videos → öffnet die Detailseite
 * - Einträge in „Als Nächstes“ (Watch Next) für angefangene Videos → spielt direkt weiter
 *
 * Welche Einträge die App schon angelegt hat, steht in den SharedPreferences „channels“
 * (Video-ID → Zeilen-ID beim TV-Provider). Fehler werden nur geloggt: ohne TV-Provider
 * (Handy, Emulator) läuft die App einfach ohne diese Reihen.
 */
object HomeChannels {
    private const val TAG = "HomeChannels"
    private const val NEW_COUNT = 20
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    /** Zuletzt geladene Videoliste, damit auch der Player nach dem Anhalten abgleichen kann. */
    @Volatile private var lastVideos: List<Video> = emptyList()

    /** Explizit an diese App (Debug- und Release-Version haben dasselbe Link-Schema). */
    private fun linkIntent(context: Context, uri: Uri): Intent =
        Intent(Intent.ACTION_VIEW, uri).setClass(context, MainActivity::class.java)

    fun playUri(id: String): Uri = Uri.Builder().scheme("enigmawelt").authority("play").appendPath(id).build()
    fun detailUri(id: String): Uri = Uri.Builder().scheme("enigmawelt").authority("video").appendPath(id).build()

    /** Beide Reihen abgleichen (nach dem Laden des Feeds und bei jeder Rückkehr in die App). */
    fun sync(context: Context, videos: List<Video>) {
        lastVideos = videos
        val app = context.applicationContext
        scope.launch {
            mutex.withLock {
                runCatching { syncNewEpisodes(app, videos) }.onFailure { Log.w(TAG, "Neue Folgen", it) }
                runCatching { syncWatchNext(app, videos) }.onFailure { Log.w(TAG, "Als Nächstes", it) }
            }
        }
    }

    /** Nur „Als Nächstes“ abgleichen, z. B. wenn der Player gestoppt wurde. */
    fun syncWatchNext(context: Context) {
        val videos = lastVideos.takeIf { it.isNotEmpty() } ?: return
        val app = context.applicationContext
        scope.launch {
            mutex.withLock {
                runCatching { syncWatchNext(app, videos) }.onFailure { Log.w(TAG, "Als Nächstes", it) }
            }
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("channels", Context.MODE_PRIVATE)

    // ---------- Reihe „Neue Folgen“ ----------

    private fun syncNewEpisodes(context: Context, videos: List<Video>) {
        val helper = PreviewChannelHelper(context)
        val prefs = prefs(context)
        val channelId = ensureChannel(context, helper)
        val wanted = videos.take(NEW_COUNT)
        val wantedKey = wanted.joinToString(",") { it.id }
        if (prefs.getString("new_ids", null) == wantedKey && prefs.getLong("new_channel", -1) == channelId) return

        // Liste hat sich geändert (neue Folge) → alte Einträge raus, alle neu in richtiger Reihenfolge
        prefs.getString("new_rows", null)?.split(",")?.mapNotNull { it.toLongOrNull() }?.forEach {
            try { helper.deletePreviewProgram(it) } catch (_: Exception) { }
        }
        val rows = wanted.mapIndexed { index, video ->
            helper.publishPreviewProgram(
                PreviewProgram.Builder()
                    .setChannelId(channelId)
                    .setType(TvContractCompat.PreviewPrograms.TYPE_CLIP)
                    .setTitle(video.title)
                    .setDescription(video.description.take(300))
                    .setPosterArtUri(video.image?.let(Uri::parse))
                    .setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9)
                    .setDurationMillis(video.lengthSeconds * 1000)
                    .setIntent(linkIntent(context, detailUri(video.id)))
                    .setInternalProviderId(video.id)
                    .setWeight(NEW_COUNT - index)   // höher = weiter vorn
                    .build()
            )
        }
        prefs.edit {
            putString("new_ids", wantedKey)
            putString("new_rows", rows.joinToString(","))
            putLong("new_channel", channelId)
        }
        Log.i(TAG, "Neue Folgen: ${rows.size} Einträge in Kanal $channelId")
    }

    /** Kanal anlegen, falls es ihn (noch) nicht gibt. Der erste Kanal einer App wird ohne Rückfrage angezeigt. */
    private fun ensureChannel(context: Context, helper: PreviewChannelHelper): Long {
        val prefs = prefs(context)
        val stored = prefs.getLong("channel_id", -1)
        if (stored >= 0 && helper.getPreviewChannel(stored) != null) return stored
        val logo = BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher)
        val channel = PreviewChannel.Builder()
            .setDisplayName(context.getString(R.string.row_new))
            .setAppLinkIntent(Intent(context, MainActivity::class.java))
            .setInternalProviderId("new")
            .setLogo(logo)
            .build()
        val id = helper.publishDefaultChannel(channel)
        prefs.edit {
            putLong("channel_id", id)
            remove("new_ids")
            remove("new_rows")
        }
        Log.i(TAG, "Kanal angelegt: $id")
        return id
    }

    // ---------- „Als Nächstes“ ----------

    private fun syncWatchNext(context: Context, videos: List<Video>) {
        val helper = PreviewChannelHelper(context)
        val prefs = prefs(context)
        val progress = context.getSharedPreferences("progress", Context.MODE_PRIVATE)
        val resume = videos.filter { progress.getLong("pos_${it.id}", 0L) > 0 }
        val resumeIds = resume.map { it.id }.toSet()

        // Nicht mehr angefangen (gesehen, zurückgesetzt) → Eintrag entfernen
        val known = prefs.all.keys.filter { it.startsWith("wn_") }.map { it.removePrefix("wn_") }
        for (id in known) {
            if (id !in resumeIds) {
                deleteWatchNext(context, prefs.getLong("wn_$id", -1))
                prefs.edit { remove("wn_$id"); remove("wnt_$id") }
            }
        }

        for (video in resume) {
            val pos = progress.getLong("pos_${video.id}", 0L)
            val time = progress.getLong("time_${video.id}", System.currentTimeMillis())
            val program = WatchNextProgram.Builder()
                .setWatchNextType(TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)
                .setType(TvContractCompat.WatchNextPrograms.TYPE_CLIP)
                .setTitle(video.title)
                .setDescription(video.description.take(300))
                .setPosterArtUri(video.image?.let(Uri::parse))
                .setPosterArtAspectRatio(TvContractCompat.WatchNextPrograms.ASPECT_RATIO_16_9)
                .setLastEngagementTimeUtcMillis(time)
                .setLastPlaybackPositionMillis(pos.toInt())
                .setDurationMillis(video.lengthSeconds * 1000)
                .setIntent(linkIntent(context, playUri(video.id)))
                .setInternalProviderId(video.id)
                .build()
            val rowId = prefs.getLong("wn_${video.id}", -1)
            val existing = if (rowId >= 0) helper.getWatchNextProgram(rowId) else null
            when {
                existing != null && existing.isBrowsable -> {
                    helper.updateWatchNextProgram(program, rowId)
                    prefs.edit { putLong("wnt_${video.id}", time) }
                }
                // vom Nutzer im Startbildschirm entfernt: erst nach erneutem Anschauen wieder anlegen
                existing != null && prefs.getLong("wnt_${video.id}", 0L) >= time -> Unit
                else -> {
                    if (existing != null) deleteWatchNext(context, rowId)
                    val id = helper.publishWatchNextProgram(program)
                    prefs.edit { putLong("wn_${video.id}", id); putLong("wnt_${video.id}", time) }
                    Log.i(TAG, "Als Nächstes: ${video.title} → $id")
                }
            }
        }
    }

    private fun deleteWatchNext(context: Context, rowId: Long) {
        if (rowId < 0) return
        try {
            context.contentResolver.delete(TvContractCompat.buildWatchNextProgramUri(rowId), null, null)
        } catch (_: Exception) { }
    }
}
