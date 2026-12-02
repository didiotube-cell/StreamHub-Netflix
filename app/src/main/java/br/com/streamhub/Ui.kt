package br.com.streamhub

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView

object Ui {
    const val BG = 0xFF141414.toInt()
    const val BG_DEEP = 0xFF000000.toInt()
    const val ACC = 0xFFE50914.toInt()
    const val DIM = 0xFFB3B3B3.toInt()
    const val CARD = 0xFF222222.toInt()
    const val BTN_DARK = 0xB3333333.toInt()

    const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    fun dp(c: Context, v: Float): Int = (v * c.resources.displayMetrics.density).toInt()

    fun rect(c: Context, color: Int, radius: Float, stroke: Int = 0, strokeWidthDp: Float = 2.5f): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(c, radius).toFloat()
            if (stroke != 0) setStroke(dp(c, strokeWidthDp), stroke)
        }

    fun text(c: Context, s: String, sp: Float, bold: Boolean, color: Int): TextView = TextView(c).apply {
        text = s
        textSize = sp
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    /** Botão padrão estilo Netflix (cinza translúcido, borda branca no foco da TV) */
    fun btn(c: Context, label: String, onClick: () -> Unit): TextView = TextView(c).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(dp(c, 16f), dp(c, 9f), dp(c, 16f), dp(c, 9f))
        isFocusable = true
        isClickable = true
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), rect(c, 0xCC4D4D4D.toInt(), 4f, Color.WHITE, 2f))
            addState(intArrayOf(android.R.attr.state_pressed), rect(c, 0x994D4D4D.toInt(), 4f))
            addState(intArrayOf(), rect(c, BTN_DARK, 4f))
        }
        setOnClickListener { onClick() }
    }

    /** Botão principal branco estilo Netflix ("▶ Assistir") */
    fun btnPrimary(c: Context, label: String, onClick: () -> Unit): TextView = TextView(c).apply {
        text = label
        setTextColor(Color.BLACK)
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(dp(c, 22f), dp(c, 10f), dp(c, 22f), dp(c, 10f))
        isFocusable = true
        isClickable = true
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), rect(c, 0xFFE6E6E6.toInt(), 4f, ACC, 2.5f))
            addState(intArrayOf(android.R.attr.state_pressed), rect(c, 0xFFCCCCCC.toInt(), 4f))
            addState(intArrayOf(), rect(c, Color.WHITE, 4f))
        }
        setOnClickListener { onClick() }
    }

    /** Botão vermelho Netflix ("Conectar", "Adicionar", etc.) */
    fun btnRed(c: Context, label: String, onClick: () -> Unit): TextView = TextView(c).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(dp(c, 20f), dp(c, 10f), dp(c, 20f), dp(c, 10f))
        isFocusable = true
        isClickable = true
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), rect(c, 0xFFF40612.toInt(), 4f, Color.WHITE, 2f))
            addState(intArrayOf(android.R.attr.state_pressed), rect(c, 0xFFB20710.toInt(), 4f))
            addState(intArrayOf(), rect(c, ACC, 4f))
        }
        setOnClickListener { onClick() }
    }

    fun edit(c: Context, hint: String): EditText = EditText(c).apply {
        this.hint = hint
        setHintTextColor(0xFF8C8C8C.toInt())
        setTextColor(Color.WHITE)
        textSize = 16f
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        setPadding(dp(c, 14f), dp(c, 12f), dp(c, 14f), dp(c, 12f))
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), rect(c, 0xFF333333.toInt(), 4f, Color.WHITE, 1.5f))
            addState(intArrayOf(), rect(c, 0xFF2B2B2B.toInt(), 4f))
        }
    }

    fun fmtTime(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format("%d:%02d:%02d", h, m, sec) else String.format("%d:%02d", m, sec)
    }
}
