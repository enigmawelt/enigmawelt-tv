package de.enigmawelt.tv

import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

sealed interface FeedState {
    data object Loading : FeedState
    /** [offline] = keine Verbindung (sonst anderer Fehler, Text in [message]). */
    data class Error(val offline: Boolean, val message: String) : FeedState
    /** [offline] = Liste stammt aus der gespeicherten Kopie. */
    data class Ready(val videos: List<Video>, val offline: Boolean) : FeedState
}

class FeedViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow<FeedState>(FeedState.Loading)
    val state: StateFlow<FeedState> = _state

    /** Neuere Version auf GitHub (einmal pro App-Start geprüft), sonst null. */
    private val _update = MutableStateFlow<UpdateInfo?>(null)
    val update: StateFlow<UpdateInfo?> = _update

    init {
        reload()
        viewModelScope.launch { _update.value = Updater.check(getApplication()) }
    }

    fun reload() {
        _state.value = FeedState.Loading
        viewModelScope.launch {
            _state.value = try {
                val app = getApplication<Application>()
                val result = FeedRepository.load(app.cacheDir, testFeedUrl(app) ?: FEED_URL)
                FeedState.Ready(result.videos, result.fromCache)
            } catch (e: IOException) {
                FeedState.Error(offline = true, message = e.message.orEmpty())
            } catch (e: Exception) {
                FeedState.Error(offline = false, message = e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /**
     * Nur in Debug-Builds: steht in files/feed_url eine Adresse, wird dieser Feed geladen (zum Testen,
     * z. B. Feed mit Kapiteln über `adb reverse`). Anlegen/Löschen per `adb shell run-as de.enigmawelt.tv …`.
     */
    private fun testFeedUrl(app: Application): String? {
        if (app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return null
        return File(app.filesDir, "feed_url").takeIf { it.exists() }?.readText()?.trim()?.ifEmpty { null }
    }

    fun find(id: String): Video? = (state.value as? FeedState.Ready)?.videos?.firstOrNull { it.id == id }
}

class MainActivity : ComponentActivity() {
    private val viewModel: FeedViewModel by viewModels()
    private lateinit var progress: ProgressStore
    /** Link von einem Eintrag auf dem Startbildschirm, wird ausgeführt, sobald der Feed da ist. */
    private var pendingLink by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        progress = ProgressStore(this)
        if (savedInstanceState == null) pendingLink = intent?.data
        setContent {
            EnigmaweltTheme {
                App(viewModel, progress, onPlay = ::play, link = pendingLink, onLinkHandled = { pendingLink = null })
            }
        }
        // Reihen auf dem Startbildschirm abgleichen: nach dem Laden und bei jeder Rückkehr in die App
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.state.collect { state ->
                    if (state is FeedState.Ready) HomeChannels.sync(this@MainActivity, state.videos)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.let { pendingLink = it }
    }

    override fun onResume() {
        super.onResume()
        progress.refresh()   // Player hat evtl. Position/Gesehen geschrieben
    }

    private fun play(video: Video, startMs: Long) {
        val url = video.streamUrl ?: return
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_ID, video.id)
                .putExtra(PlayerActivity.EXTRA_URL, url)
                .putExtra(PlayerActivity.EXTRA_TITLE, video.title)
                .putExtra(PlayerActivity.EXTRA_START, startMs)
                .putExtra(PlayerActivity.EXTRA_CHAPTER_STARTS, video.chapters.map { it.startMs }.toLongArray())
                .putExtra(PlayerActivity.EXTRA_CHAPTER_TITLES, video.chapters.map { it.title }.toTypedArray())
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun EnigmaweltTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF2FA84F),      // Grün aus dem Logo
            secondary = Color(0xFF2D5BD8),    // Blau aus dem Logo
            tertiary = Color(0xFFE53935),     // Rot aus dem Logo
            background = Color(0xFF0B0F14),
            surface = Color(0xFF151B23),
        ),
    ) {
        // Ohne Surface ist die Textfarbe sonst schwarz
        CompositionLocalProvider(LocalContentColor provides Color(0xFFECEFF4), content = content)
    }
}

@Composable
private fun App(
    viewModel: FeedViewModel,
    progress: ProgressStore,
    onPlay: (Video, Long) -> Unit,
    link: Uri?,
    onLinkHandled: () -> Unit,
) {
    val nav = rememberNavController()
    val state by viewModel.state.collectAsState()
    val update by viewModel.update.collectAsState()

    // enigmawelt://video/<id> → Detailseite, enigmawelt://play/<id> → Detailseite und gleich weiterspielen
    LaunchedEffect(link, state) {
        val uri = link ?: return@LaunchedEffect
        val ready = state as? FeedState.Ready ?: return@LaunchedEffect
        onLinkHandled()
        val id = uri.pathSegments.firstOrNull() ?: return@LaunchedEffect
        val video = ready.videos.firstOrNull { it.id == id } ?: return@LaunchedEffect
        nav.navigate("detail/$id") {
            popUpTo("home")
            launchSingleTop = true
        }
        if (uri.host == "play") onPlay(video, progress.position(video.id))
    }
    // Zustand von Startseite und Suche liegt oberhalb der Navigation,
    // damit Fokus, Scrollposition und Suchbegriff nach „Zurück“ erhalten bleiben.
    val browse = remember { BrowseState() }
    val search = remember { SearchState() }

    NavHost(navController = nav, startDestination = "home") {
        composable("home") {
            HomeScreen(
                state = state,
                progress = progress,
                browse = browse,
                onRetry = viewModel::reload,
                onOpen = { nav.navigate("detail/${it.id}") },
                onSearch = { nav.navigate("search") },
                update = update,
                onUpdate = { nav.navigate("update") },
            )
        }
        composable("update") {
            val info = update
            if (info == null) nav.popBackStack() else UpdateScreen(info)
        }
        composable("search") {
            val videos = (state as? FeedState.Ready)?.videos.orEmpty()
            SearchScreen(
                videos = videos,
                progress = progress,
                search = search,
                onOpen = { nav.navigate("detail/${it.id}") },
            )
        }
        composable("detail/{id}") { entry ->
            val video = entry.arguments?.getString("id")?.let(viewModel::find)
            if (video == null) {
                nav.popBackStack()
            } else {
                DetailScreen(
                    video = video,
                    progress = progress,
                    onPlay = { startMs -> onPlay(video, startMs) },
                )
            }
        }
    }
}
