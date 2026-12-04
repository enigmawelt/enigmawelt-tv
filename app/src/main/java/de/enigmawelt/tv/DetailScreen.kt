package de.enigmawelt.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import coil3.compose.AsyncImage

@Composable
fun DetailScreen(video: Video, progress: ProgressStore, onPlay: (startMs: Long) -> Unit) {
    progress.version  // nach Player-Rückkehr oder Umschalten „Gesehen“ neu zeichnen
    val resumeMs = progress.position(video.id)
    val watched = progress.isWatched(video.id)
    val focus = remember { FocusRequester() }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AsyncImage(
            model = video.image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            alpha = 0.35f,
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to MaterialTheme.colorScheme.background,
                    0.6f to MaterialTheme.colorScheme.background.copy(alpha = 0.7f),
                    1f to Color.Transparent,
                )
            )
        )
        // Oben Text und Bild nebeneinander, darunter Knöpfe und Kapitel über die ganze Breite
        Column(
            Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 40.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(video.title, style = MaterialTheme.typography.displaySmall, maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        metaLine(video, watched),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        video.description,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = if (video.chapters.isEmpty()) 7 else 5,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(40.dp))
                AsyncImage(
                    model = video.image,
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(width = 400.dp, height = 225.dp),
                )
            }
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button(onClick = { onPlay(resumeMs) }, modifier = Modifier.focusRequester(focus)) {
                    Text(
                        if (resumeMs > 0) stringResource(R.string.resume_at, formatTime(resumeMs))
                        else stringResource(R.string.play)
                    )
                }
                if (resumeMs > 0) {
                    OutlinedButton(onClick = { onPlay(0L) }) {
                        Text(stringResource(R.string.from_start))
                    }
                }
                OutlinedButton(onClick = { progress.setWatched(video.id, !watched) }) {
                    Text(stringResource(if (watched) R.string.mark_unwatched else R.string.mark_watched))
                }
            }
            if (video.chapters.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                Text(stringResource(R.string.chapters), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                // Kapitel direkt anspringen
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(video.chapters) { chapter ->
                        OutlinedButton(onClick = { onPlay(chapter.startMs) }) {
                            Text(
                                formatTime(chapter.startMs) + "  " + chapter.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { focus.tryFocus() }
}
