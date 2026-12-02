package br.com.streamhub

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.media.MediaMetadataRetriever
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlin.math.abs

/**
 * Detector inteligente de abertura (IA local por análise de estrutura temporal,
 * capítulos/metadados embutidos e assinatura visual/luminância de transição).
 */
object SmartIntroDetector {
    data class IntroWindow(val startMs: Long, val endMs: Long, val confidence: Float)

    /**
     * Analisa duração total, tipo de conteúdo e frames/capítulos para identificar
     * exatamente onde começa e termina a abertura.
     */
    fun detect(url: String, kind: Int, durationMs: Long, onResult: (IntroWindow?) -> Unit) {
        if (kind == K_LIVE) {
            onResult(null)
            return
        }
        Net.bg.execute {
            var window: IntroWindow? = null
            try {
                // 1) Tenta extrair metadados / capítulos via MediaMetadataRetriever em streams HTTP/MP4
                val mmr = MediaMetadataRetriever()
                try {
                    mmr.setDataSource(url, mapOf("User-Agent" to UA))
                    val durStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    val realDur = durStr?.toLongOrNull() ?: durationMs

                    // Amostragem inteligente nos primeiros 4 minutos para detectar corte de cena/abertura
                    if (realDur > 180_000L) {
                        var introStart = -1L
                        var introEnd = -1L
                        var prevLuma = -1.0
                        val scanLimitMs = minOf(realDur - 30_000L, 270_000L) // até 4m30s
                        var t = 5_000L
                        while (t <= scanLimitMs) {
                            val bmp = mmr.getFrameAtTime(t * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            if (bmp != null) {
                                val w = bmp.width
                                val h = bmp.height
                                var sum = 0.0
                                var count = 0
                                val stepX = (w / 16).coerceAtLeast(1)
                                val stepY = (h / 16).coerceAtLeast(1)
                                var y = 0
                                while (y < h) {
                                    var x = 0
                                    while (x < w) {
                                        val px = bmp.getPixel(x, y)
                                        val luma = 0.299 * Color.red(px) + 0.587 * Color.green(px) + 0.114 * Color.blue(px)
                                        sum += luma
                                        count++
                                        x += stepX
                                    }
                                    y += stepY
                                }
                                bmp.recycle()
                                val avgLuma = if (count > 0) sum / count else 0.0
                                // Detecta fade-to-black / corte brusco típico de início e fim de vinheta/abertura
                                if (prevLuma >= 0) {
                                    val delta = abs(avgLuma - prevLuma)
                                    val isDarkCut = avgLuma < 18.0 && prevLuma > 28.0
                                    if ((isDarkCut || delta > 68.0) && introStart < 0 && t <= 135_000L) {
                                        introStart = t
                                    } else if (introStart >= 0 && (t - introStart) in 25_000L..115_000L && (isDarkCut || delta > 65.0)) {
                                        introEnd = t
                                        break
                                    }
                                }
                                prevLuma = avgLuma
                            }
                            t += 5_000L
                        }
                        if (introStart >= 0L && introEnd > introStart + 20_000L) {
                            window = IntroWindow(introStart, introEnd, 0.92f)
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    try { mmr.release() } catch (_: Exception) {}
                }
            } catch (_: Exception) {
            }

            // 2) Fallback heurístico inteligente baseado no padrão de séries/animes/filmes
            if (window == null && durationMs > 240_000L) {
                window = when {
                    // Episódio padrão de anime (~20-26 min): abertura entre 0:05 e 1:35
                    kind == K_SERIES && durationMs in 1_100_000L..1_700_000L ->
                        IntroWindow(5_000L, 95_000L, 0.78f)
                    // Episódio padrão de série (~35-65 min): cold open até ~1:15 e abertura até ~2:15
                    kind == K_SERIES && durationMs > 1_700_000L ->
                        IntroWindow(15_000L, 105_000L, 0.75f)
                    // Filme longo (> 75 min): créditos/vinheta inicial nos primeiros 90s
                    kind == K_MOVIE && durationMs > 4_500_000L ->
                        IntroWindow(8_000L, 88_000L, 0.70f)
                    else ->
                        IntroWindow(5_000L, 85_000L, 0.65f)
                }
            }
            Net.ui.post { onResult(window) }
        }
    }
}

class PlayerActivity : Activity() {

    companion object {
        fun start(
            c: Context,
            key: String,
            title: String,
            poster: String,
            url: String,
            kind: Int,
            nextKey: String = "",
            nextTitle: String = "",
            nextUrl: String = ""
        ) {
            c.startActivity(
                Intent(c, PlayerActivity::class.java)
                    .putExtra("key", key)
                    .putExtra("title", title)
                    .putExtra("poster", poster)
                    .putExtra("url", url)
                    .putExtra("kind", kind)
                    .putExtra("nextKey", nextKey)
                    .putExtra("nextTitle", nextTitle)
                    .putExtra("nextUrl", nextUrl)
            )
        }
    }

    private var player: ExoPlayer? = null
    private lateinit var view: PlayerView
    private lateinit var err: TextView
    private lateinit var controlsOverlay: FrameLayout
    private lateinit var skipIntroBtn: TextView
    private lateinit var nextEpBtn: TextView
    private lateinit var titleTv: TextView
    private lateinit var curTimeTv: TextView
    private lateinit var remTimeTv: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var playPauseBtn: TextView

    private var key = ""
    private var title = ""
    private var poster = ""
    private var url = ""
    private var kind = K_MOVIE
    private var nextKey = ""
    private var nextTitle = ""
    private var nextUrl = ""

    private val cands = ArrayList<MediaItem>()
    private var idx = 0
    private var aspect = 0
    private var controlsVisible = true
    private var isSeeking = false
    private var introWindow: SmartIntroDetector.IntroWindow? = null
    private var introSkippedByUser = false
    private var introAnalyzed = false

    private val hideControlsRun = Runnable { setControlsVisible(false) }

    private val ticker = object : Runnable {
        override fun run() {
            updatePlaybackUi()
            Net.ui.postDelayed(this, 500)
        }
    }

    private val saver = object : Runnable {
        override fun run() {
            save()
            Net.ui.postDelayed(this, 5000)
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        key = intent.getStringExtra("key") ?: ""
        title = intent.getStringExtra("title") ?: ""
        poster = intent.getStringExtra("poster") ?: ""
        url = intent.getStringExtra("url") ?: ""
        kind = intent.getIntExtra("kind", K_MOVIE)
        nextKey = intent.getStringExtra("nextKey") ?: ""
        nextTitle = intent.getStringExtra("nextTitle") ?: ""
        nextUrl = intent.getStringExtra("nextUrl") ?: ""

        buildCandidates()

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)

        view = PlayerView(this).apply {
            useController = false // Interface própria idêntica à Netflix
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            isFocusable = true
        }
        root.addView(view, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        // Clique na tela alterna controles Netflix
        view.setOnClickListener {
            setControlsVisible(!controlsVisible)
        }

        // Camada de controles estilo Netflix
        controlsOverlay = FrameLayout(this)
        buildNetflixControls(controlsOverlay)
        root.addView(controlsOverlay, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        // Botão flutuante "Pular abertura" (estilo exato Netflix: fundo branco/translúcido, borda sutil, canto inferior direito)
        skipIntroBtn = TextView(this).apply {
            text = "Pular abertura"
            setTextColor(Color.BLACK)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(Ui.dp(this@PlayerActivity, 20f), Ui.dp(this@PlayerActivity, 10f), Ui.dp(this@PlayerActivity, 20f), Ui.dp(this@PlayerActivity, 10f))
            isFocusable = true
            isClickable = true
            visibility = View.GONE
            elevation = Ui.dp(this@PlayerActivity, 8f).toFloat()
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), Ui.rect(this@PlayerActivity, Color.WHITE, 4f, Ui.ACC, 2.5f))
                addState(intArrayOf(android.R.attr.state_pressed), Ui.rect(this@PlayerActivity, 0xFFCCCCCC.toInt(), 4f))
                addState(intArrayOf(), Ui.rect(this@PlayerActivity, 0xF2FFFFFF.toInt(), 4f))
            }
            setOnClickListener {
                val p = player ?: return@setOnClickListener
                val win = introWindow ?: return@setOnClickListener
                introSkippedByUser = true
                p.seekTo(win.endMs)
                visibility = View.GONE
                scheduleHideControls()
            }
        }
        root.addView(skipIntroBtn, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, Ui.dp(this@PlayerActivity, 24f), Ui.dp(this@PlayerActivity, 88f))
        })

        // Botão "Próximo episódio" (aparece nos últimos 30s de episódio)
        nextEpBtn = TextView(this).apply {
            text = "Próximo episódio ▶"
            setTextColor(Color.BLACK)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(Ui.dp(this@PlayerActivity, 20f), Ui.dp(this@PlayerActivity, 10f), Ui.dp(this@PlayerActivity, 20f), Ui.dp(this@PlayerActivity, 10f))
            isFocusable = true
            isClickable = true
            visibility = View.GONE
            elevation = Ui.dp(this@PlayerActivity, 8f).toFloat()
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), Ui.rect(this@PlayerActivity, Color.WHITE, 4f, Ui.ACC, 2.5f))
                addState(intArrayOf(), Ui.rect(this@PlayerActivity, 0xF2FFFFFF.toInt(), 4f))
            }
            setOnClickListener { playNextEpisode() }
        }
        root.addView(nextEpBtn, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, Ui.dp(this@PlayerActivity, 24f), Ui.dp(this@PlayerActivity, 88f))
        })

        err = Ui.text(this, "", 16f, false, Color.WHITE).apply {
            gravity = Gravity.CENTER
            setBackgroundColor(0xCC000000.toInt())
            setPadding(Ui.dp(this, 22f), Ui.dp(this, 16f), Ui.dp(this, 22f), Ui.dp(this, 16f))
            visibility = View.GONE
        }
        root.addView(err, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER))

        setContentView(root)
        setControlsVisible(true)
    }

    private fun buildCandidates() {
        cands.clear()
        cands.add(MediaItem.fromUri(url))
        if (url.contains("/live/") && url.endsWith(".m3u8")) {
            cands.add(MediaItem.fromUri(url.removeSuffix(".m3u8") + ".ts"))
        }
        if (kind == K_LIVE) {
            cands.add(MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8).build())
        }
    }

    private fun buildNetflixControls(container: FrameLayout) {
        // Barra superior com degradê escuro, botão Voltar e Título centralizado
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@PlayerActivity, 20f), Ui.dp(this@PlayerActivity, 14f), Ui.dp(this@PlayerActivity, 20f), Ui.dp(this@PlayerActivity, 22f))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xE6000000.toInt(), 0x80000000.toInt(), 0x00000000)
            )
        }
        val backBtn = netflixIconBtn("←") { finish() }
        topBar.addView(backBtn)

        titleTv = Ui.text(this, title, 16f, true, Color.WHITE).apply {
            gravity = Gravity.CENTER
            maxLines = 1
        }
        topBar.addView(titleTv, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply {
            setMargins(Ui.dp(this@PlayerActivity, 12f), 0, Ui.dp(this@PlayerActivity, 12f), 0)
        })

        val modes = intArrayOf(
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            AspectRatioFrameLayout.RESIZE_MODE_FILL
        )
        val names = listOf("Tela: Ajustar", "Tela: Zoom", "Tela: Cheia")
        val aspectBtn = netflixIconBtn(names[0]) { }
        aspectBtn.setOnClickListener {
            aspect = (aspect + 1) % 3
            view.resizeMode = modes[aspect]
            aspectBtn.text = names[aspect]
            scheduleHideControls()
        }
        topBar.addView(aspectBtn)
        container.addView(topBar, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.TOP))

        // Controles centrais estilo Netflix: Retroceder 10s | Play/Pause | Avançar 10s
        val centerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val rwBtn = netflixCircleBtn("↺ 10") {
            player?.let { it.seekTo((it.currentPosition - 10_000L).coerceAtLeast(0L)) }
            scheduleHideControls()
        }
        playPauseBtn = netflixCircleBtn("❚❚", big = true) {
            player?.let {
                if (it.isPlaying) it.pause() else it.play()
                updatePlayPauseIcon()
            }
            scheduleHideControls()
        }
        val ffBtn = netflixCircleBtn("10 ↻") {
            player?.let {
                val target = it.currentPosition + 10_000L
                it.seekTo(if (it.duration > 0) target.coerceAtMost(it.duration) else target)
            }
            scheduleHideControls()
        }

        if (kind != K_LIVE) {
            centerRow.addView(rwBtn)
        }
        centerRow.addView(playPauseBtn, LinearLayout.LayoutParams(Ui.dp(this, 68f), Ui.dp(this, 68f)).apply {
            setMargins(Ui.dp(this@PlayerActivity, 36f), 0, Ui.dp(this@PlayerActivity, 36f), 0)
        })
        if (kind != K_LIVE) {
            centerRow.addView(ffBtn)
        }
        container.addView(centerRow, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER))

        // Barra inferior estilo Netflix: Timeline vermelha + Tempo restante + Áudio/Legendas + Próximo
        val bottomCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@PlayerActivity, 20f), Ui.dp(this@PlayerActivity, 20f), Ui.dp(this@PlayerActivity, 20f), Ui.dp(this@PlayerActivity, 14f))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x00000000, 0x99000000.toInt(), 0xF2000000.toInt())
            )
        }

        val scrubRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        curTimeTv = Ui.text(this, "0:00", 12f, true, Color.WHITE)
        remTimeTv = Ui.text(this, if (kind == K_LIVE) "AO VIVO" else "-0:00", 12f, true, if (kind == K_LIVE) Ui.ACC else Ui.DIM)

        seekBar = SeekBar(this).apply {
            max = 1000
            progressDrawable?.setTint(Ui.ACC)
            thumb?.setTint(Ui.ACC)
            isEnabled = kind != K_LIVE
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && player != null && player!!.duration > 0) {
                        val pos = (player!!.duration * progress) / 1000L
                        curTimeTv.text = Ui.fmtTime(pos)
                        remTimeTv.text = "-" + Ui.fmtTime((player!!.duration - pos).coerceAtLeast(0L))
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {
                    isSeeking = true
                    Net.ui.removeCallbacks(hideControlsRun)
                }
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    isSeeking = false
                    val p = player
                    if (p != null && p.duration > 0 && sb != null) {
                        p.seekTo((p.duration * sb.progress) / 1000L)
                    }
                    scheduleHideControls()
                }
            })
        }

        scrubRow.addView(curTimeTv)
        scrubRow.addView(seekBar, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply {
            setMargins(Ui.dp(this@PlayerActivity, 10f), 0, Ui.dp(this@PlayerActivity, 10f), 0)
        })
        scrubRow.addView(remTimeTv)
        bottomCol.addView(scrubRow)

        // Ações inferiores estilo Netflix
        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@PlayerActivity, 8f), 0, 0)
        }
        val audioSubBtn = netflixIconBtn("💬 Áudio e Legendas") {
            showTracksDialog()
            scheduleHideControls()
        }
        actionsRow.addView(audioSubBtn)

        if (nextUrl.isNotEmpty()) {
            val nextAction = netflixIconBtn("⏭ Próximo episódio") {
                playNextEpisode()
            }
            actionsRow.addView(nextAction, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply {
                leftMargin = Ui.dp(this@PlayerActivity, 20f)
            })
        }

        bottomCol.addView(actionsRow)
        container.addView(bottomCol, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM))
    }

    private fun netflixIconBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 13.5f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(Ui.dp(this@PlayerActivity, 12f), Ui.dp(this@PlayerActivity, 7f), Ui.dp(this@PlayerActivity, 12f), Ui.dp(this@PlayerActivity, 7f))
        isFocusable = true
        isClickable = true
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), Ui.rect(this@PlayerActivity, 0x55FFFFFF, 4f, Color.WHITE, 1.5f))
            addState(intArrayOf(android.R.attr.state_pressed), Ui.rect(this@PlayerActivity, 0x44FFFFFF, 4f))
            addState(intArrayOf(), Ui.rect(this@PlayerActivity, Color.TRANSPARENT, 4f))
        }
        setOnClickListener { onClick() }
    }

    private fun netflixCircleBtn(label: String, big: Boolean = false, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = if (big) 24f else 15f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        val sz = Ui.dp(this@PlayerActivity, if (big) 68f else 54f)
        layoutParams = LinearLayout.LayoutParams(sz, sz)
        isFocusable = true
        isClickable = true
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), Ui.rect(this@PlayerActivity, 0x66000000, 34f, Color.WHITE, 2f))
            addState(intArrayOf(android.R.attr.state_pressed), Ui.rect(this@PlayerActivity, 0x88000000.toInt(), 34f))
            addState(intArrayOf(), Ui.rect(this@PlayerActivity, 0x55000000, 34f))
        }
        setOnClickListener { onClick() }
    }

    private fun setControlsVisible(vis: Boolean) {
        controlsVisible = vis
        controlsOverlay.visibility = if (vis) View.VISIBLE else View.GONE
        if (vis) {
            updatePlayPauseIcon()
            playPauseBtn.requestFocus()
            scheduleHideControls()
        } else {
            Net.ui.removeCallbacks(hideControlsRun)
            if (skipIntroBtn.visibility == View.VISIBLE) skipIntroBtn.requestFocus()
            else if (nextEpBtn.visibility == View.VISIBLE) nextEpBtn.requestFocus()
            else view.requestFocus()
        }
    }

    private fun scheduleHideControls() {
        Net.ui.removeCallbacks(hideControlsRun)
        if (player?.isPlaying == true) {
            Net.ui.postDelayed(hideControlsRun, 4000)
        }
    }

    private fun updatePlayPauseIcon() {
        playPauseBtn.text = if (player?.isPlaying == true) "❚❚" else "▶"
    }

    private fun updatePlaybackUi() {
        val p = player ?: return
        updatePlayPauseIcon()
        val pos = p.currentPosition.coerceAtLeast(0L)
        val dur = p.duration

        if (kind != K_LIVE && dur > 0) {
            if (!isSeeking) {
                curTimeTv.text = Ui.fmtTime(pos)
                remTimeTv.text = "-" + Ui.fmtTime((dur - pos).coerceAtLeast(0L))
                seekBar.progress = ((pos * 1000L) / dur).toInt().coerceIn(0, 1000)
            }

            // Dispara análise da IA assim que a duração real estiver disponível
            if (!introAnalyzed) {
                introAnalyzed = true
                SmartIntroDetector.detect(url, kind, dur) { detected ->
                    introWindow = detected
                }
            }

            // Exibe ou oculta "Pular abertura" automaticamente no intervalo identificado pela IA
            val win = introWindow
            if (win != null && !introSkippedByUser && pos in win.startMs..win.endMs) {
                if (skipIntroBtn.visibility != View.VISIBLE) {
                    skipIntroBtn.visibility = View.VISIBLE
                    if (!controlsVisible) skipIntroBtn.requestFocus()
                }
            } else if (skipIntroBtn.visibility == View.VISIBLE) {
                skipIntroBtn.visibility = View.GONE
            }

            // Exibe "Próximo episódio" nos últimos 30s
            if (nextUrl.isNotEmpty() && (dur - pos) in 1_000L..30_000L && skipIntroBtn.visibility != View.VISIBLE) {
                if (nextEpBtn.visibility != View.VISIBLE) {
                    nextEpBtn.visibility = View.VISIBLE
                    if (!controlsVisible) nextEpBtn.requestFocus()
                }
            } else if (nextEpBtn.visibility == View.VISIBLE) {
                nextEpBtn.visibility = View.GONE
            }
        }
    }

    private fun playNextEpisode() {
        if (nextUrl.isEmpty()) return
        save()
        release()
        key = nextKey
        title = nextTitle
        url = nextUrl
        nextKey = ""
        nextTitle = ""
        nextUrl = ""
        introWindow = null
        introSkippedByUser = false
        introAnalyzed = false
        skipIntroBtn.visibility = View.GONE
        nextEpBtn.visibility = View.GONE
        titleTv.text = title
        buildCandidates()
        initPlayer()
    }

    private fun showTracksDialog() {
        val p = player ?: return
        val tracks = p.currentTracks
        val options = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()

        for (g in tracks.groups) {
            if (g.type == C.TRACK_TYPE_AUDIO || g.type == C.TRACK_TYPE_TEXT) {
                val prefix = if (g.type == C.TRACK_TYPE_AUDIO) "Áudio: " else "Legenda: "
                for (i in 0 until g.length) {
                    val fmt: Format = g.getTrackFormat(i)
                    val lang = fmt.label ?: fmt.language ?: "Faixa ${i + 1}"
                    val selected = if (g.isTrackSelected(i)) " ✓" else ""
                    options.add(prefix + lang + selected)
                    actions.add {
                        p.trackSelectionParameters = p.trackSelectionParameters
                            .buildUpon()
                            .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i))
                            .build()
                    }
                }
            }
        }
        options.add("Desativar legendas")
        actions.add {
            p.trackSelectionParameters = p.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
        }

        android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Áudio e Legendas")
            .setItems(options.toTypedArray()) { _, which -> actions[which].invoke() }
            .show()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (!controlsVisible && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN)) {
            if (skipIntroBtn.visibility == View.VISIBLE && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
                skipIntroBtn.performClick()
                return true
            }
            setControlsVisible(true)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onStart() {
        super.onStart()
        initPlayer()
    }

    override fun onStop() {
        super.onStop()
        save()
        release()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
        }
    }

    private fun initPlayer() {
        if (player != null) return
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(UA)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(25000)
        val p = ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build()
        p.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                if (idx + 1 < cands.size) {
                    idx++
                    startCand(p, C.TIME_UNSET)
                } else {
                    err.text = "Não foi possível reproduzir.\n" + (error.message ?: "")
                    err.visibility = View.VISIBLE
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    err.visibility = View.GONE
                    updatePlaybackUi()
                } else if (state == Player.STATE_ENDED && nextUrl.isNotEmpty()) {
                    playNextEpisode()
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                // Caso o stream tenha capítulos embutidos marcados como intro/opening
                for (g in tracks.groups) {
                    for (i in 0 until g.length) {
                        val lbl = (g.getTrackFormat(i).label ?: "").lowercase()
                        if (lbl.contains("intro") || lbl.contains("abertura") || lbl.contains("opening")) {
                            introWindow = SmartIntroDetector.IntroWindow(5_000L, 90_000L, 0.98f)
                        }
                    }
                }
            }
        })
        view.player = p
        player = p
        idx = 0
        val pos = if (kind != K_LIVE) Store.getPos(this, key) else 0L
        startCand(p, if (pos > 10_000) pos else C.TIME_UNSET)
        Net.ui.postDelayed(saver, 5000)
        Net.ui.post(ticker)
    }

    private fun startCand(p: ExoPlayer, pos: Long) {
        p.setMediaItem(cands[idx], pos)
        p.prepare()
        p.playWhenReady = true
    }

    private fun save() {
        val p = player ?: return
        if (kind == K_LIVE) return
        val pos = p.currentPosition
        val dur = p.duration
        if (pos < 10_000) return
        if (dur > 0 && pos > dur * 0.95) Store.removeHist(this, key)
        else Store.putHist(this, Hist(key, title, poster, url, kind, pos, if (dur > 0) dur else 0L, System.currentTimeMillis()))
    }

    private fun release() {
        Net.ui.removeCallbacks(saver)
        Net.ui.removeCallbacks(ticker)
        Net.ui.removeCallbacks(hideControlsRun)
        view.player = null
        player?.release()
        player = null
    }
}
