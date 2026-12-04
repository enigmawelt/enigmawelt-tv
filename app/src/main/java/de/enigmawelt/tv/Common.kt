package de.enigmawelt.tv

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage

/** Video-Karte (16:9) mit Fortschrittsbalken („Weiterschauen“) und Haken für „Gesehen“. Breite gibt der Aufrufer vor. */
@Composable
fun VideoCard(
    video: Video,
    progress: ProgressStore,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    progress.version  // bei Änderungen neu zeichnen
    val watched = progress.isWatched(video.id)
    val fraction = progressFraction(progress, video)
    Card(
        onClick = onClick,
        modifier = modifier.aspectRatio(16f / 9f),
        scale = CardDefaults.scale(focusedScale = 1.08f),
    ) {
        Box(Modifier.fillMaxSize()) {
            AsyncImage(
                model = video.image,
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (watched) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(8.dp).size(28.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✓", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (fraction > 0f) {
                Box(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().height(5.dp)
                        .background(Color.Black.copy(alpha = 0.6f))
                ) {
                    Box(
                        Modifier.fillMaxWidth(fraction).height(5.dp)
                            .background(MaterialTheme.colorScheme.tertiary)
                    )
                }
            }
        }
    }
}

private fun progressFraction(progress: ProgressStore, video: Video): Float {
    val pos = progress.position(video.id)
    if (pos <= 0 || video.lengthSeconds <= 0) return 0f
    // mindestens ein kleines Stück zeigen, damit man den Balken auch nach kurzer Zeit sieht
    return (pos / 1000f / video.lengthSeconds).coerceIn(0.03f, 1f)
}

/** „28.11.2026 · 35 Min. · Workshop · Tutorial“ (+ „Gesehen“) */
@Composable
fun metaLine(video: Video, watched: Boolean = false): String {
    val parts = mutableListOf<String>()
    formatDate(video.date)?.let(parts::add)
    if (video.lengthSeconds > 0) parts += stringResource(R.string.minutes, (video.lengthSeconds + 30) / 60)
    parts += video.categories.filter { it != "Episoden" }
    if (watched) parts += "✓ " + stringResource(R.string.watched)
    return parts.joinToString("  ·  ")
}

/** "2026-11-28T17:00:00.000Z" → "28.11.2026" */
fun formatDate(iso: String): String? {
    if (iso.length < 10) return null
    val (y, m, d) = iso.substring(0, 10).split("-").takeIf { it.size == 3 } ?: return null
    return "$d.$m.$y"
}

/** Fokus setzen, ohne abzustürzen, wenn das Ziel gerade nicht angezeigt wird. */
fun FocusRequester.tryFocus(): Boolean =
    runCatching { requestFocus() }.map { (it as Any?) != false }.getOrDefault(false)

/** Schaltet das automatische Scrollen zum fokussierten Element ab (die Startseite scrollt selbst). */
@OptIn(ExperimentalFoundationApi::class)
object NoAutoScroll : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}
