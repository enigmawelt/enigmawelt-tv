package de.enigmawelt.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import java.util.Locale

/** Zustand der Suche, oberhalb der Navigation: Suchbegriff und gewählter Treffer bleiben nach „Zurück“. */
class SearchState {
    val text = TextFieldState()
    var lastQuery = ""
    val grid = LazyGridState()
    var lastIndex = -1
    val field = FocusRequester()
    val restore = FocusRequester()
}

/** Alle Wörter des Suchbegriffs müssen in Titel, Stichwörtern, Kategorien oder Beschreibung vorkommen. */
fun searchVideos(videos: List<Video>, query: String): List<Video> {
    val words = query.lowercase(Locale.GERMAN).split(Regex("\\s+")).filter { it.isNotBlank() }
    if (words.isEmpty()) return emptyList()
    return videos.filter { v ->
        val text = buildString {
            append(v.title); append(' ')
            v.tags.forEach { append(it); append(' ') }
            v.categories.forEach { append(it); append(' ') }
            append(v.description)
        }.lowercase(Locale.GERMAN)
        words.all { it in text }
    }
}

@Composable
fun SearchScreen(
    videos: List<Video>,
    progress: ProgressStore,
    search: SearchState,
    onOpen: (Video) -> Unit,
) {
    val query = search.text.text.toString()
    if (query != search.lastQuery) {   // neuer Suchbegriff → gemerkten Treffer vergessen
        search.lastQuery = query
        search.lastIndex = -1
    }
    val results = remember(videos, query) { searchVideos(videos, query) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var fieldFocused by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .padding(start = 48.dp, end = 48.dp, top = 32.dp)
    ) {
        Text(stringResource(R.string.search), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))
        BasicTextField(
            state = search.text,
            lineLimits = TextFieldLineLimits.SingleLine,
            textStyle = TextStyle(color = Color.White, fontSize = 22.sp),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = {
                keyboard?.hide()
                focusManager.moveFocus(FocusDirection.Down)
            },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(search.field)
                .onFocusChanged { fieldFocused = it.isFocused }
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                .border(
                    2.dp,
                    if (fieldFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
                    RoundedCornerShape(12.dp),
                )
                .padding(horizontal = 20.dp, vertical = 14.dp),
            decorator = { inner ->
                Box {
                    if (query.isEmpty()) {
                        Text(stringResource(R.string.search_hint), color = Color.Gray, fontSize = 22.sp)
                    }
                    inner()
                }
            },
        )
        Spacer(Modifier.height(12.dp))
        if (query.isNotBlank()) {
            Text(
                if (results.isEmpty()) stringResource(R.string.search_none)
                else stringResource(R.string.search_results, results.size),
                style = MaterialTheme.typography.labelLarge,
                color = Color.Gray,
            )
        }
        Spacer(Modifier.height(12.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            state = search.grid,
            contentPadding = PaddingValues(top = 8.dp, bottom = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            itemsIndexed(results, key = { _, v -> v.id }) { index, video ->
                Column {
                    VideoCard(
                        video = video,
                        progress = progress,
                        onClick = { onOpen(video) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (index == search.lastIndex) Modifier.focusRequester(search.restore) else Modifier)
                            .onFocusChanged { if (it.isFocused) search.lastIndex = index },
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        video.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    // Zurück aus der Detailseite: wieder auf den gewählten Treffer, sonst ins Suchfeld
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (!(search.lastIndex in results.indices && search.restore.tryFocus())) search.field.tryFocus()
    }
}
