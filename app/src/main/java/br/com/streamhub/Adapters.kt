package br.com.streamhub

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load

class Card(
    val title: String,
    val poster: String,
    val kind: Int,
    val data: Any,
    val progress: Float = 0f,
    val subtitle: String = ""
)

class Row(val title: String, val cards: List<Card>, val wide: Boolean)

class CardAdapter(
    private val cards: List<Card>,
    private val wide: Boolean,
    private val click: (Card) -> Unit
) : RecyclerView.Adapter<CardAdapter.VH>() {

    class VH(
        val root: FrameLayout,
        val img: ImageView,
        val badge: TextView,
        val label: TextView,
        val progBg: View,
        val progFill: View
    ) : RecyclerView.ViewHolder(root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val c = parent.context
        val w = Ui.dp(c, if (wide) 210f else 124f)
        val h = Ui.dp(c, if (wide) 118f else 186f)
        val m = Ui.dp(c, 4f)
        val root = FrameLayout(c)
        root.layoutParams = RecyclerView.LayoutParams(w, h).apply { setMargins(m, m, m, m) }
        root.isFocusable = true
        root.isClickable = true
        root.background = Ui.rect(c, Ui.CARD, 4f)
        root.foreground = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), Ui.rect(c, Color.TRANSPARENT, 4f, Color.WHITE, 2.5f))
            addState(intArrayOf(), Ui.rect(c, Color.TRANSPARENT, 4f))
        }

        val img = ImageView(c)
        img.scaleType = if (wide) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
        if (wide) img.setPadding(m * 3, m * 3, m * 3, m * 5)
        root.addView(img, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        // Selo "N" estilo Netflix no canto superior esquerdo
        val badge = TextView(c).apply {
            text = "N"
            setTextColor(Ui.ACC)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(Ui.dp(c, 6f), Ui.dp(c, 2f), Ui.dp(c, 6f), Ui.dp(c, 2f))
        }
        root.addView(badge, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.TOP or Gravity.START))

        // Degradê inferior + título
        val bottomBox = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x00000000, 0xCC000000.toInt(), 0xF2000000.toInt())
            )
        }
        val label = TextView(c).apply {
            setTextColor(Color.WHITE)
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(Ui.dp(c, 6f), Ui.dp(c, 10f), Ui.dp(c, 6f), Ui.dp(c, 5f))
        }
        bottomBox.addView(label)

        // Barra vermelha de progresso (Continuar assistindo)
        val progWrap = FrameLayout(c).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 3f))
        }
        val progBg = View(c).apply { setBackgroundColor(0x55FFFFFF) }
        val progFill = View(c).apply { setBackgroundColor(Ui.ACC) }
        progWrap.addView(progBg, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        progWrap.addView(progFill, FrameLayout.LayoutParams(0, Ui.MATCH))
        bottomBox.addView(progWrap)

        root.addView(bottomBox, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM))

        root.setOnFocusChangeListener { v, f ->
            v.animate().scaleX(if (f) 1.08f else 1f).scaleY(if (f) 1.08f else 1f).setDuration(120).start()
            if (f) v.bringToFront()
        }
        return VH(root, img, badge, label, progBg, progFill)
    }

    override fun onBindViewHolder(h: VH, i: Int) {
        val cd = cards[i]
        h.label.text = cd.title
        h.badge.visibility = if (cd.kind == K_LIVE) View.GONE else View.VISIBLE
        if (cd.poster.isNotEmpty()) h.img.load(cd.poster) { crossfade(true) } else h.img.setImageDrawable(null)

        if (cd.progress > 0f) {
            h.progBg.visibility = View.VISIBLE
            h.progFill.visibility = View.VISIBLE
            h.root.post {
                val totalW = h.root.width
                if (totalW > 0) {
                    val lp = h.progFill.layoutParams
                    lp.width = (totalW * cd.progress.coerceIn(0.05f, 1f)).toInt()
                    h.progFill.layoutParams = lp
                }
            }
        } else {
            h.progBg.visibility = View.GONE
            h.progFill.visibility = View.GONE
        }

        h.root.setOnClickListener { click(cd) }
    }

    override fun getItemCount() = cards.size
}

class RowsAdapter(
    private val hero: Card?,
    private val rows: List<Row>,
    private val click: (Card) -> Unit,
    private val onHeroFav: ((Card) -> Unit)? = null,
    private val isHeroFav: Boolean = false
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    class RowVH(val root: LinearLayout, val title: TextView, val list: RecyclerView) : RecyclerView.ViewHolder(root)
    class HeroVH(
        val root: FrameLayout,
        val img: ImageView,
        val tag: TextView,
        val title: TextView,
        val meta: TextView,
        val play: TextView,
        val myList: TextView
    ) : RecyclerView.ViewHolder(root)

    private val off get() = if (hero != null) 1 else 0

    override fun getItemViewType(position: Int) = if (hero != null && position == 0) 0 else 1

    override fun getItemCount() = rows.size + off

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val c = parent.context
        if (viewType == 0) {
            val hgt = (c.resources.displayMetrics.heightPixels * 0.48f).toInt().coerceAtLeast(Ui.dp(c, 260f))
            val root = FrameLayout(c)
            root.layoutParams = RecyclerView.LayoutParams(Ui.MATCH, hgt)

            val img = ImageView(c)
            img.scaleType = ImageView.ScaleType.CENTER_CROP
            root.addView(img, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

            // Degradê superior suave (para o menu topo) + degradê inferior fundindo com #141414
            val topShade = View(c).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(0xCC141414.toInt(), 0x00141414)
                )
            }
            root.addView(topShade, FrameLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 90f), Gravity.TOP))

            val bottomShade = View(c).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(0x00141414, 0x66141414, 0xE6141414.toInt(), Ui.BG)
                )
            }
            root.addView(bottomShade, FrameLayout.LayoutParams(Ui.MATCH, (hgt * 0.72f).toInt(), Gravity.BOTTOM))

            val col = LinearLayout(c)
            col.orientation = LinearLayout.VERTICAL
            col.gravity = Gravity.CENTER_HORIZONTAL
            col.setPadding(Ui.dp(c, 20f), 0, Ui.dp(c, 20f), Ui.dp(c, 14f))

            val tag = Ui.text(c, "N  DESTAQUE", 12f, true, Ui.ACC).apply {
                letterSpacing = 0.14f
            }
            col.addView(tag)

            val title = Ui.text(c, "", 28f, true, Color.WHITE).apply {
                maxLines = 2
                gravity = Gravity.CENTER
                ellipsize = TextUtils.TruncateAt.END
                setShadowLayer(8f, 0f, 3f, Color.BLACK)
            }
            col.addView(title, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.dp(c, 4f) })

            val meta = Ui.text(c, "", 13f, false, 0xFFE5E5E5.toInt()).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            col.addView(meta, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.dp(c, 6f) })

            val btnRow = LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            val play = Ui.btnPrimary(c, "▶  Assistir") { }
            val myList = Ui.btn(c, "+ Minha lista") { }
            btnRow.addView(play)
            btnRow.addView(myList, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply {
                leftMargin = Ui.dp(c, 12f)
            })
            col.addView(btnRow, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply {
                topMargin = Ui.dp(c, 12f)
            })

            root.addView(col, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM))
            return HeroVH(root, img, tag, title, meta, play, myList)
        }

        val root = LinearLayout(c)
        root.orientation = LinearLayout.VERTICAL
        root.layoutParams = RecyclerView.LayoutParams(Ui.MATCH, Ui.WRAP)
        root.clipChildren = false
        val title = Ui.text(c, "", 17f, true, 0xFFE5E5E5.toInt())
        title.setPadding(Ui.dp(c, 16f), Ui.dp(c, 14f), Ui.dp(c, 16f), Ui.dp(c, 4f))
        root.addView(title)
        val list = RecyclerView(c)
        list.layoutManager = LinearLayoutManager(c, LinearLayoutManager.HORIZONTAL, false)
        list.clipChildren = false
        list.clipToPadding = false
        list.setPadding(Ui.dp(c, 12f), Ui.dp(c, 4f), Ui.dp(c, 12f), Ui.dp(c, 6f))
        root.addView(list, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        return RowVH(root, title, list)
    }

    override fun onBindViewHolder(h: RecyclerView.ViewHolder, position: Int) {
        if (h is HeroVH && hero != null) {
            h.title.text = hero.title
            h.tag.text = when (hero.kind) {
                K_SERIES -> "N  SÉRIE EM ALTA"
                K_MOVIE -> "N  FILME EM ALTA"
                else -> "N  AO VIVO"
            }
            h.meta.text = hero.subtitle.ifEmpty {
                when (hero.kind) {
                    K_SERIES -> "Série  •  Catálogo"
                    K_MOVIE -> "Filme  •  Catálogo"
                    else -> "Transmissão ao vivo"
                }
            }
            if (hero.poster.isNotEmpty()) h.img.load(hero.poster) { crossfade(true) } else h.img.setImageDrawable(null)
            h.play.setOnClickListener { click(hero) }
            h.root.setOnClickListener { click(hero) }
            h.myList.text = if (isHeroFav) "✓ Na minha lista" else "+ Minha lista"
            h.myList.setOnClickListener {
                if (onHeroFav != null) onHeroFav.invoke(hero) else click(hero)
            }
        } else if (h is RowVH) {
            val r = rows[position - off]
            h.title.text = r.title
            h.list.adapter = CardAdapter(r.cards, r.wide, click)
        }
    }
}
