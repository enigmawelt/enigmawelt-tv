package de.enigmawelt.tv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/**
 * Merkt sich je Video, wo es zuletzt angehalten wurde („Weiterschauen“) und ob es gesehen wurde.
 * [version] ändert sich bei jeder Änderung, damit die Oberfläche neu rechnet.
 */
class ProgressStore(context: Context) {
    private val prefs = context.getSharedPreferences("progress", Context.MODE_PRIVATE)

    var version by mutableIntStateOf(0)
        private set

    /** Nach Rückkehr aus dem Player (der schreibt mit eigener Instanz) neu lesen lassen. */
    fun refresh() { version++ }

    fun position(videoId: String): Long = prefs.getLong("pos_$videoId", 0L)

    fun lastWatched(videoId: String): Long = prefs.getLong("time_$videoId", 0L)

    fun isWatched(videoId: String): Boolean = prefs.getBoolean("seen_$videoId", false)

    fun setWatched(videoId: String, watched: Boolean) {
        prefs.edit {
            if (watched) {
                putBoolean("seen_$videoId", true)
                remove("pos_$videoId")
                remove("time_$videoId")
            } else {
                remove("seen_$videoId")
            }
        }
        version++
    }

    fun save(videoId: String, positionMs: Long, durationMs: Long) {
        when {
            // Fast am Ende: als gesehen markieren, nicht mehr in „Weiterschauen“
            durationMs > 0 && positionMs > durationMs * 95 / 100 -> setWatched(videoId, true)
            // Ganz am Anfang: nichts merken
            positionMs < 30_000 -> prefs.edit {
                remove("pos_$videoId")
                remove("time_$videoId")
            }
            else -> prefs.edit {
                putLong("pos_$videoId", positionMs)
                putLong("time_$videoId", System.currentTimeMillis())
            }
        }
        version++
    }
}

fun formatTime(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
