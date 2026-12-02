package br.com.streamhub

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import coil.load

class DetailActivity : Activity() {

    private var item: Item? = null
    private var playBtn: TextView? = null
    private var favBtn: TextView? = null
    private var plotTv: TextView? = null
    private var extraTv: TextView? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val info = Session.info
        val x = Session.catalog?.byKey?.get(intent.getStringExtra("key") ?: "")
        if (x == null || info == null) { finish(); return }
        item = x

        val sc = ScrollView(this)
        sc.setBackgroundColor(Ui.BG)
        val rootCol = LinearLayout(this)
        rootCol.orientation = LinearLayout.VERTICAL
        sc.addView(rootCol)

        // Banner superior estilo Netflix com botão Voltar
        val heroFrame = FrameLayout(this)
        val heroH = Ui.dp(this, 230f)
        val backdrop = ImageView(this).apply {
            scaleType = if (x.kind == K_LIVE) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(0xFF0A0A0A.toInt())
        }
        if (x.poster.isNotEmpty()) backdrop.load(x.poster) { crossfade(true) }
        heroFrame.addView(backdrop, FrameLayout.LayoutParams(Ui.MATCH, heroH))

        val shade = android.view.View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x66141414, 0x33141414, 0xE6141414.toInt(), Ui.BG)
            )
        }
        heroFrame.addView(shade, FrameLayout.LayoutParams(Ui.MATCH, heroH))

        val backBtn = Ui.btn(this, "← Voltar") { finish() }
        heroFrame.addView(backBtn, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.TOP or Gravity.START).apply {
            setMargins(Ui.dp(this@DetailActivity, 16f), Ui.dp(this@DetailActivity, 14f), 0, 0)
        })
        rootCol.addView(heroFrame)

        // Conteúdo principal
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val pad = Ui.dp(this, 18f)
        col.setPadding(pad, 0, pad, Ui.dp(this, 28f))

        val tag = Ui.text(this, when (x.kind) {
            K_LIVE -> "N  AO VIVO"
            K_MOVIE -> "N  FILME"
            else -> "N  SÉRIE"
        }, 12f, true, Ui.ACC).apply { letterSpacing = 0.14f }
        col.addView(tag)

        val titleTv = Ui.text(this, x.title, 26f, true, Color.WHITE)
        col.addView(titleTv, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply {
            topMargin = Ui.dp(this@DetailActivity, 4f)
        })

        val kindName = when (x.kind) { K_LIVE -> "Canal ao vivo"; K_MOVIE -> "Filme"; else -> "Série" }
        val meta = listOf(
            if (x.rating.isNotEmpty() && x.rating != "0") "★ ${x.rating}" else "",
            kindName,
            x.group
        ).filter { it.isNotEmpty() }.joinToString("   •   ")
        val metaTv = Ui.text(this, meta, 13f, true, 0xFF46D369.toInt())
        metaTv.setPadding(0, Ui.dp(this, 6f), 0, Ui.dp(this, 12f))
        col.addView(metaTv)

        // Botões estilo Netflix (Assistir em branco + Minha Lista em cinza escuro)
        val btns = LinearLayout(this)
        btns.orientation = LinearLayout.HORIZONTAL
        val pb = Ui.btnPrimary(this, "▶  Assistir") {
            PlayerActivity.start(this, x.key, x.title, x.poster, x.url, x.kind)
        }
        playBtn = pb
        if (x.direct) {
            btns.addView(pb, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        }
        val fb = Ui.btn(this, "+ Minha lista") {
            Store.toggleFav(this, x.key)
            refreshButtons()
        }
        favBtn = fb
        btns.addView(fb, LinearLayout.LayoutParams(
            if (x.direct) Ui.WRAP else Ui.MATCH,
            Ui.WRAP
        ).apply {
            if (x.direct) leftMargin = Ui.dp(this@DetailActivity, 10f)
        })
        col.addView(btns)

        val plot = Ui.text(this, x.plot, 14.5f, false, 0xFFE5E5E5.toInt()).apply {
            setLineSpacing(Ui.dp(this@DetailActivity, 3f).toFloat(), 1f)
        }
        plot.setPadding(0, Ui.dp(this, 14f), 0, 0)
        plotTv = plot
        col.addView(plot)

        val extra = Ui.text(this, "", 14f, false, Ui.DIM)
        extra.setPadding(0, Ui.dp(this, 10f), 0, 0)
        extraTv = extra
        col.addView(extra)

        rootCol.addView(col)
        setContentView(sc)
        refreshButtons()

        if (info.type == "xtream") {
            Net.bg.execute {
                try {
                    when {
                        x.kind == K_MOVIE -> {
                            val t = Loader.vodInfo(info, x)
                            Net.ui.post { if (t.isNotEmpty()) plotTv?.text = t }
                        }
                        x.kind == K_LIVE -> {
                            val e = Loader.epg(info, x)
                            Net.ui.post {
                                if (e.isNotEmpty()) {
                                    extraTv?.text = "Agora:  " + e[0] + (if (e.size > 1) "\n\nA seguir:  " + e.drop(1).joinToString("\n") else "")
                                }
                            }
                        }
                        !x.direct -> {
                            val sd = Loader.seriesInfo(info, x)
                            Net.ui.post { showSeries(sd, col, x) }
                        }
                    }
                } catch (e: Exception) {
                    if (!x.direct) Net.ui.post { col.addView(Ui.text(this, "Não consegui carregar os episódios.", 14f, false, Ui.DIM)) }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshButtons()
    }

    private fun refreshButtons() {
        val x = item ?: return
        val pos = Store.getPos(this, x.key)
        playBtn?.text = if (x.kind != K_LIVE && pos > 10_000) "▶  Continuar (" + Ui.fmtTime(pos) + ")" else "▶  Assistir"
        favBtn?.text = if (Store.isFav(this, x.key)) "✓ Na minha lista" else "+ Minha lista"
    }

    private fun showSeries(sd: SeriesData, col: LinearLayout, x: Item) {
        if (sd.plot.isNotEmpty()) plotTv?.text = sd.plot
        if (sd.seasons.isEmpty()) {
            col.addView(Ui.text(this, "Nenhum episódio encontrado.", 14f, false, Ui.DIM))
            return
        }

        val header = Ui.text(this, "Episódios", 18f, true, Color.WHITE)
        header.setPadding(0, Ui.dp(this, 18f), 0, Ui.dp(this, 8f))
        col.addView(header)

        val srow = LinearLayout(this)
        srow.orientation = LinearLayout.HORIZONTAL
        val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        hs.addView(srow)
        val eps = LinearLayout(this)
        eps.orientation = LinearLayout.VERTICAL

        val seasonBtns = HashMap<Int, TextView>()

        fun fill(s: Int) {
            for ((sn, btn) in seasonBtns) {
                btn.alpha = if (sn == s) 1f else 0.55f
            }
            eps.removeAllViews()
            val list = sd.seasons[s] ?: emptyList()
            for ((idx, e) in list.withIndex()) {
                val nextEp = list.getOrNull(idx + 1)
                val pos = Store.getPos(this, e.key)

                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(Ui.dp(this@DetailActivity, 10f), Ui.dp(this@DetailActivity, 10f), Ui.dp(this@DetailActivity, 10f), Ui.dp(this@DetailActivity, 10f))
                    isFocusable = true
                    isClickable = true
                    background = android.graphics.drawable.StateListDrawable().apply {
                        addState(intArrayOf(android.R.attr.state_focused), Ui.rect(this@DetailActivity, 0xFF2E2E2E.toInt(), 6f, Color.WHITE, 2f))
                        addState(intArrayOf(android.R.attr.state_pressed), Ui.rect(this@DetailActivity, 0xFF262626.toInt(), 6f))
                        addState(intArrayOf(), Ui.rect(this@DetailActivity, 0xFF1C1C1C.toInt(), 6f))
                    }
                    setOnClickListener {
                        PlayerActivity.start(
                            this@DetailActivity,
                            e.key,
                            x.title + " – T" + s + ":E" + e.num + " " + e.title,
                            e.poster.ifEmpty { x.poster },
                            e.url,
                            K_SERIES,
                            nextEp?.key ?: "",
                            if (nextEp != null) x.title + " – T" + s + ":E" + nextEp.num + " " + nextEp.title else "",
                            nextEp?.url ?: ""
                        )
                    }
                }

                val thumb = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    background = Ui.rect(this@DetailActivity, Ui.CARD, 4f)
                }
                val thumbUrl = e.poster.ifEmpty { x.poster }
                if (thumbUrl.isNotEmpty()) thumb.load(thumbUrl) { crossfade(true) }
                row.addView(thumb, LinearLayout.LayoutParams(Ui.dp(this, 120f), Ui.dp(this, 68f)))

                val infoCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(Ui.dp(this@DetailActivity, 12f), 0, 0, 0)
                }
                val epTitle = Ui.text(this, "${e.num}. ${e.title}", 15f, true, Color.WHITE).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                infoCol.addView(epTitle)

                val subParts = ArrayList<String>()
                if (e.duration.isNotEmpty()) subParts.add(e.duration)
                if (pos > 10_000) subParts.add("Parou em ${Ui.fmtTime(pos)}")
                if (subParts.isNotEmpty()) {
                    infoCol.addView(Ui.text(this, subParts.joinToString("  •  "), 12f, false, Ui.ACC).apply {
                        setPadding(0, Ui.dp(this@DetailActivity, 2f), 0, 0)
                    })
                }
                if (e.plot.isNotEmpty()) {
                    infoCol.addView(Ui.text(this, e.plot, 12.5f, false, Ui.DIM).apply {
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                        setPadding(0, Ui.dp(this@DetailActivity, 3f), 0, 0)
                    })
                }
                row.addView(infoCol, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                eps.addView(row, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply {
                    topMargin = Ui.dp(this@DetailActivity, 8f)
                })
            }
        }

        for (s in sd.seasons.keys) {
            val sb = Ui.btn(this, "Temporada $s") { fill(s) }
            seasonBtns[s] = sb
            srow.addView(sb, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply {
                rightMargin = Ui.dp(this@DetailActivity, 8f)
            })
        }
        col.addView(hs)
        col.addView(eps, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply {
            topMargin = Ui.dp(this@DetailActivity, 6f)
        })
        fill(sd.seasons.keys.first())
    }
}
