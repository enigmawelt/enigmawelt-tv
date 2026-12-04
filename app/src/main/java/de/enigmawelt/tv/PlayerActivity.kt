package de.enigmawelt.tv

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView

/** Vollbild-Player (Media3/ExoPlayer). HLS passt die Qualität selbst an die Leitung an. */
@UnstableApi
class PlayerActivity : ComponentActivity() {

    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_URL = "url"
        const val EXTRA_TITLE = "title"
        const val EXTRA_START = "start"
        const val EXTRA_CHAPTER_STARTS = "chapterStarts"
        const val EXTRA_CHAPTER_TITLES = "chapterTitles"
    }

    private var player: ExoPlayer? = null
    private lateinit var view: PlayerView
    private lateinit var progress: ProgressStore
    private lateinit var videoId: String
    private var chapters: List<Chapter> = emptyList()
    private lateinit var chapterLabel: TextView
    private val handler = Handler(Looper.getMainLooper())
    /** Zuletzt angezeigtes Kapitel; -2 = noch nicht bestimmt (beim Start nichts einblenden). */
    private var lastChapter = -2
    private val hideLabel = Runnable { chapterLabel.visibility = View.GONE }
    /** Prüft zweimal pro Sekunde, ob ein neues Kapitel begonnen hat (Sprung oder normales Weiterlaufen). */
    private val updateLabel = object : Runnable {
        override fun run() {
            checkChapter()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        progress = ProgressStore(this)
        videoId = intent.getStringExtra(EXTRA_ID).orEmpty()
        val starts = intent.getLongArrayExtra(EXTRA_CHAPTER_STARTS) ?: LongArray(0)
        val titles = intent.getStringArrayExtra(EXTRA_CHAPTER_TITLES) ?: emptyArray()
        chapters = starts.indices.filter { it < titles.size }.map { Chapter(starts[it], titles[it]) }

        view = PlayerView(this).apply {
            setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
            controllerShowTimeoutMs = 4000
            // Kapitel als Markierungen auf der Zeitleiste (erste bei 0:00 weglassen)
            val marks = chapters.map { it.startMs }.filter { it > 0 }.toLongArray()
            if (marks.isNotEmpty()) setExtraAdGroupMarkers(marks, BooleanArray(marks.size))
        }
        // Kapitel oben links, nur kurz nach einem Kapitelwechsel
        chapterLabel = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setBackgroundColor(0x99000000.toInt())
            val pad = (12 * resources.displayMetrics.density).toInt()
            setPadding(pad * 2, pad, pad * 2, pad)
            visibility = View.GONE
        }
        val margin = (32 * resources.displayMetrics.density).toInt()
        setContentView(FrameLayout(this).apply {
            addView(view)
            addView(chapterLabel, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START,
            ).apply { setMargins(margin, margin, margin, margin) })
        })
    }

    private fun checkChapter(position: Long? = null) {
        val pos = position ?: player?.currentPosition ?: return
        val i = chapters.indexAt(pos)
        if (i == lastChapter) return
        val first = lastChapter == -2
        lastChapter = i
        if (first || i < 0) return
        chapterLabel.text = getString(R.string.chapter_label, i + 1, chapters.size, chapters[i].title)
        chapterLabel.visibility = View.VISIBLE
        handler.removeCallbacks(hideLabel)
        handler.postDelayed(hideLabel, 2500)
    }

    /** Zum nächsten (+1) oder vorigen (-1) Kapitel springen. „Zurück“ innerhalb der ersten 3 s → voriges Kapitel. */
    private fun jumpChapter(direction: Int): Boolean {
        val exo = player ?: return false
        if (chapters.isEmpty()) return false
        val pos = exo.currentPosition
        val i = chapters.indexAt(pos)
        val target = if (direction > 0) chapters.getOrNull(i + 1)
        else if (i >= 0 && pos - chapters[i].startMs > 3000) chapters[i]
        else chapters.getOrNull(i - 1) ?: chapters.first()
        target ?: return true
        exo.seekTo(target.startMs)
        checkChapter(target.startMs)   // sofort einblenden, nicht erst beim nächsten Prüfen
        return true
    }

    override fun onStart() {
        super.onStart()
        val url = intent.getStringExtra(EXTRA_URL) ?: return finish()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val start = savedPosition ?: intent.getLongExtra(EXTRA_START, 0L)

        val http = DefaultHttpDataSource.Factory().setUserAgent(USER_AGENT)
        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(30_000)
            .build()
        exo.setMediaItem(
            MediaItem.Builder()
                .setUri(url)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
                .build(),
            start,
        )
        exo.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(this@PlayerActivity, getString(R.string.playback_error), Toast.LENGTH_LONG).show()
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    progress.setWatched(videoId, true)   // gesehen → aus „Weiterschauen“ entfernen
                    finish()
                }
            }
        })
        exo.playWhenReady = true
        exo.prepare()
        player = exo
        lastChapter = -2
        if (chapters.isNotEmpty()) handler.post(updateLabel)
        // Mit Kapiteln: die Knöpfe |◀ ▶| der Bedienleiste springen zum vorigen/nächsten Kapitel
        view.player = if (chapters.isEmpty()) exo else object : ForwardingPlayer(exo) {
            override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
                .add(Player.COMMAND_SEEK_TO_NEXT).add(Player.COMMAND_SEEK_TO_PREVIOUS).build()
            override fun isCommandAvailable(command: Int): Boolean =
                command == Player.COMMAND_SEEK_TO_NEXT || command == Player.COMMAND_SEEK_TO_PREVIOUS ||
                    super.isCommandAvailable(command)
            override fun seekToNext() { jumpChapter(1) }
            override fun seekToPrevious() { jumpChapter(-1) }
        }
    }

    private var savedPosition: Long? = null

    // Position schon in onPause speichern: onStop kommt erst, nachdem die Detailseite wieder
    // aufgenommen wurde – sonst zeigt „Weiter ab“ dort noch die alte Zeit.
    override fun onPause() {
        super.onPause()
        player?.let {
            if (it.playbackState != Player.STATE_ENDED) {
                savedPosition = it.currentPosition
                progress.save(videoId, it.currentPosition, it.duration)
            }
        }
        HomeChannels.syncWatchNext(this)   // „Als Nächstes“ auf dem Startbildschirm aktualisieren
    }

    override fun onStop() {
        super.onStop()
        handler.removeCallbacks(updateLabel)
        handler.removeCallbacks(hideLabel)
        chapterLabel.visibility = View.GONE
        player?.release()
        player = null
        view.player = null
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // PlayerView blendet bei Steuerkreuz-Tasten die Bedienleiste ein und verarbeitet Play/Pause/Spulen.
        // Zurück geht an die Activity (Player schließen).
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        // Kapitel: Nächster/Voriger-Tasten und Kanal hoch/runter (falls die Fernbedienung sie hat)
        val chapterDir = when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_CHANNEL_UP -> 1
            KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_CHANNEL_DOWN -> -1
            else -> 0
        }
        if (chapterDir != 0 && chapters.isNotEmpty()) {
            if (event.action == KeyEvent.ACTION_DOWN) jumpChapter(chapterDir)
            return true
        }
        return view.dispatchKeyEvent(event) || super.dispatchKeyEvent(event)
    }
}
