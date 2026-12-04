package de.enigmawelt.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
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
import kotlinx.coroutines.launch

/** Reihenfolge der Kategorie-Reihen. „Episoden“ (= alle) wird nicht als eigene Reihe gezeigt. */
private val CATEGORY_ORDER = listOf(
    "Tutorial", "Review", "Plugin", "A-Z OpenATV", "iOS und Android",
    "Preview", "Skin", "Workshop", "Talk", "Unboxing", "Projekte",
)

private data class VideoRow(val title: String, val videos: List<Video>)

/**
 * Zustand der Startseite. Liegt oberhalb der Navigation, damit nach „Zurück“ aus Detail oder Suche
 * dieselbe Reihe, dieselbe Karte und dieselbe Scrollposition wieder da sind.
 * Pro Reihe: Scrollposition, zuletzt gewählte Karte und ein FocusRequester für diese Karte.
 */
class BrowseState {
    val list = LazyListState()
    val rowStates = mutableMapOf<String, LazyListState>()
    val lastIndex = mutableMapOf<String, Int>()
    val restore = mutableMapOf<String, FocusRequester>()
    var focusedRow: String? = null
    var focusedVideo by mutableStateOf<Video?>(null)
    /** Gesetzt beim Öffnen der Suche, damit „Zurück“ wieder auf dem Knopf „Suchen“ landet. */
    var returnToSearch = false
    val searchButton = FocusRequester()
}

@Composable
fun HomeScreen(
    state: FeedState,
    progress: ProgressStore,
    browse: BrowseState,
    onRetry: () -> Unit,
    onOpen: (Video) -> Unit,
    onSearch: () -> Unit,
    update: UpdateInfo? = null,
    onUpdate: () -> Unit = {},
) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        when (state) {
            FeedState.Loading -> Text(
                stringResource(R.string.loading),
                modifier = Modifier.align(Alignment.Center),
                style = MaterialTheme.typography.titleLarge,
            )
            is FeedState.Error -> ErrorView(state, onRetry, Modifier.align(Alignment.Center))
            is FeedState.Ready -> VideoBrowser(state.videos, state.offline, progress, browse, onOpen, onSearch, update, onUpdate)
        }
    }
}

@Composable
private fun ErrorView(error: FeedState.Error, onRetry: () -> Unit, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            stringResource(if (error.offline) R.string.error_offline else R.string.error_loading),
            style = MaterialTheme.typography.titleLarge,
        )
        if (error.message.isNotBlank()) {
            Text(error.message, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        }
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRetry, modifier = Modifier.focusRequester(focus)) {
            Text(stringResource(R.string.retry))
        }
    }
    LaunchedEffect(Unit) { focus.tryFocus() }
}

@Composable
private fun VideoBrowser(
    videos: List<Video>,
    offline: Boolean,
    progress: ProgressStore,
    browse: BrowseState,
    onOpen: (Video) -> Unit,
    onSearch: () -> Unit,
    update: UpdateInfo?,
    onUpdate: () -> Unit,
) {
    val continueTitle = stringResource(R.string.row_continue)
    val newTitle = stringResource(R.string.row_new)
    val allTitle = stringResource(R.string.row_all)
    val version = progress.version
    val rows = remember(videos, version) {
        buildList {
            val resume = videos.filter { progress.position(it.id) > 0 }
                .sortedByDescending { progress.lastWatched(it.id) }
            if (resume.isNotEmpty()) add(VideoRow(continueTitle, resume))
            add(VideoRow(newTitle, videos.take(20)))
            for (cat in CATEGORY_ORDER) {
                val list = videos.filter { cat in it.categories }
                if (list.isNotEmpty()) add(VideoRow(cat, list))
            }
            add(VideoRow(allTitle, videos))
        }
    }
    val firstCard = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    // Für die Reihen selbst (LazyRow) das normale Scrollverhalten behalten
    val rowSpec = LocalBringIntoViewSpec.current

    Column(Modifier.fillMaxSize()) {
        Hero(
            video = browse.focusedVideo ?: videos.firstOrNull(),
            offline = offline,
            searchModifier = Modifier.focusRequester(browse.searchButton),
            onSearch = {
                browse.returnToSearch = true
                onSearch()
            },
            update = update,
            onUpdate = onUpdate,
        )
        // Ausgewählte Reihe samt Überschrift exakt oben einrasten lassen: automatisches Scrollen der
        // Liste aus, stattdessen beim Fokuswechsel genau auf den Anfang der Reihe scrollen.
        CompositionLocalProvider(LocalBringIntoViewSpec provides NoAutoScroll) {
            LazyColumn(
                state = browse.list,
                modifier = Modifier.fillMaxWidth().weight(1f),
                // viel Platz unten, damit auch die letzten Reihen oben einrasten können
                contentPadding = PaddingValues(bottom = 400.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(rows, key = { _, row -> row.title }) { index, row ->
                    Column(Modifier.onFocusChanged {
                        if (it.hasFocus) {
                            browse.focusedRow = row.title
                            scope.launch { browse.list.animateScrollToItem(index) }
                        }
                    }) {
                        Text(
                            row.title,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(start = 48.dp, top = 8.dp, bottom = 8.dp),
                        )
                        val rowState = browse.rowStates.getOrPut(row.title) { LazyListState() }
                        val restoreCard = browse.restore.getOrPut(row.title) { FocusRequester() }
                        val selected = (browse.lastIndex[row.title] ?: 0).coerceIn(0, row.videos.lastIndex)
                        CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
                            LazyRow(
                                state = rowState,
                                modifier = Modifier.focusRestorer(restoreCard),
                                contentPadding = PaddingValues(horizontal = 48.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                itemsIndexed(row.videos, key = { _, v -> v.id }) { cardIndex, video ->
                                    VideoCard(
                                        video = video,
                                        progress = progress,
                                        onClick = { onOpen(video) },
                                        modifier = Modifier
                                            .width(240.dp)
                                            .then(if (index == 0 && cardIndex == 0) Modifier.focusRequester(firstCard) else Modifier)
                                            .then(if (cardIndex == selected) Modifier.focusRequester(restoreCard) else Modifier)
                                            .onFocusChanged {
                                                if (it.isFocused) {
                                                    browse.returnToSearch = false
                                                    browse.focusedVideo = video
                                                    browse.lastIndex[row.title] = cardIndex
                                                }
                                            },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Fokus beim Betreten: dort weitermachen, wo man war (Suche-Knopf oder zuletzt gewählte Karte)
    LaunchedEffect(Unit) {
        withFrameNanos { }
        val target = if (browse.returnToSearch) browse.searchButton
        else browse.focusedRow?.let { browse.restore[it] }
        if (target?.tryFocus() != true) firstCard.tryFocus()
    }
}

@Composable
private fun Hero(
    video: Video?,
    offline: Boolean,
    searchModifier: Modifier,
    onSearch: () -> Unit,
    update: UpdateInfo?,
    onUpdate: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().height(260.dp)) {
        if (video != null) {
            AsyncImage(
                model = video.image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        0f to MaterialTheme.colorScheme.background,
                        0.55f to MaterialTheme.colorScheme.background.copy(alpha = 0.85f),
                        1f to Color.Transparent,
                    )
                )
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0.6f to Color.Transparent, 1f to MaterialTheme.colorScheme.background)
                )
            )
            Column(Modifier.padding(start = 48.dp, top = 32.dp).width(560.dp)) {
                Text(
                    video.title,
                    style = MaterialTheme.typography.headlineMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    metaLine(video),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    video.description,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (offline) {
                Text(
                    stringResource(R.string.offline_notice),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
                Spacer(Modifier.width(16.dp))
            }
            if (update != null) {
                Button(onClick = onUpdate) {
                    Text(stringResource(R.string.update_available, update.versionName))
                }
                Spacer(Modifier.width(16.dp))
            }
            OutlinedButton(onClick = onSearch, modifier = searchModifier) {
                Text(stringResource(R.string.search))
            }
        }
    }
}
