package com.afluffywaffle.adbwifi

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Part of the page that is rebuilt only when [show] gets a new key: redraws are slow on e-ink. */
@SuppressLint("ViewConstructor")
class Section(c: Context) : LinearLayout(c) {
    private var shown: String? = null

    init {
        orientation = VERTICAL
    }

    fun show(key: String, build: LinearLayout.() -> Unit) {
        if (key == shown) return
        shown = key
        removeAllViews()
        build()
    }
}

/**
 * The app's controls, built in code (no XML, no appcompat). Black on white with plain borders and
 * no shadows or color, so they stay clear on e-ink.
 */
class Ui(private val c: Context) {

    fun dp(v: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), c.resources.displayMetrics
    ).toInt()

    fun space(size: Int): View =
        View(c).apply { layoutParams = LinearLayout.LayoutParams(dp(size), dp(size)) }

    fun line(): View = View(c).apply {
        setBackgroundColor(Color.LTGRAY)
        layoutParams = LinearLayout.LayoutParams(FILL, dp(1))
    }

    fun column() = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }

    fun card() = column().apply {
        background = box(filled = false, radius = 12)
        setPadding(dp(16), dp(12), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(FILL, WRAP)
    }

    /** [start] takes the free width, [end] sits at the right edge. */
    fun row(start: View, end: View) = LinearLayout(c).apply {
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(FILL, WRAP)
        addView(start, LinearLayout.LayoutParams(0, WRAP, 1f))
        addView(end)
    }

    // ---- Text ----

    fun title(s: String) = text(s, 20f).apply { typeface = Typeface.DEFAULT_BOLD }
    fun body(s: String) = text(s, 16f)
    fun label(s: String) = text(s, 14f, Color.DKGRAY)
    fun note(s: String) = text(s, 14f, Color.DKGRAY)
    fun big(s: String) = text(s, 48f).apply {
        typeface = Typeface.DEFAULT_BOLD
        includeFontPadding = false
    }
    fun code(s: String) = text(s, 18f).apply { typeface = Typeface.MONOSPACE }

    private fun text(s: String, size: Float, color: Int = Color.BLACK) = TextView(c).apply {
        text = s
        textSize = size
        setTextColor(color)
    }

    // ---- Controls ----

    fun smallButton(s: String, onClick: () -> Unit): Button = flat(s, onClick).apply {
        setPadding(dp(14), 0, dp(14), 0)
        background = box(filled = false, radius = 8)
    }

    fun day(s: String, chosen: Boolean, onClick: () -> Unit): Button = flat(s, onClick).apply {
        setPadding(0, 0, 0, 0)
        paint(chosen, 8)
        layoutParams = LinearLayout.LayoutParams(0, dp(TOUCH), 1f).apply { marginEnd = dp(4) }
    }

    fun link(s: String, onClick: () -> Unit): TextView = text(s, 14f).apply {
        paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
        gravity = Gravity.CENTER_VERTICAL
        minHeight = dp(40)
        layoutParams = LinearLayout.LayoutParams(WRAP, WRAP)
        setOnClickListener { onClick() }
    }

    /** One choice out of several, side by side; the [chosen] one is black (-1: none). */
    fun segments(labels: List<String>, chosen: Int, fill: Boolean = false, onPick: (Int) -> Unit) =
        LinearLayout(c).apply {
            background = box(filled = false, radius = 8)
            setPadding(dp(2), dp(2), dp(2), dp(2))
            layoutParams = LinearLayout.LayoutParams(if (fill) FILL else WRAP, WRAP)
            labels.forEachIndexed { i, s ->
                addView(flat(s) { onPick(i) }.apply {
                    setPadding(dp(4), 0, dp(4), 0)
                    if (i == chosen) paint(true, 6)
                    layoutParams =
                        if (fill) LinearLayout.LayoutParams(0, dp(TOUCH), 1f)
                        else LinearLayout.LayoutParams(dp(68), dp(TOUCH))
                })
            }
        }

    /** A row in a list where one is chosen. */
    fun option(name: String, detail: String, chosen: Boolean, onClick: () -> Unit) =
        LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            setPadding(0, dp(6), 0, dp(6))
            isSelected = chosen
            addView(View(c).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.WHITE)
                    setStroke(dp(if (chosen) 6 else 2), Color.BLACK)
                }
            }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(12) })
            addView(body(name).apply {
                if (chosen) typeface = Typeface.DEFAULT_BOLD
            }, LinearLayout.LayoutParams(0, WRAP, 1f))
            if (detail.isNotEmpty()) addView(note(detail).apply {
                gravity = Gravity.END
            }, LinearLayout.LayoutParams(0, WRAP, 1f))
            setOnClickListener { onClick() }
        }

    private fun flat(s: String, onClick: () -> Unit) = Button(c).apply {
        text = s
        textSize = 15f
        isAllCaps = false
        gravity = Gravity.CENTER
        minWidth = 0
        minimumWidth = 0
        minHeight = 0
        minimumHeight = 0
        stateListAnimator = null // no shadow
        background = null
        setTextColor(Color.BLACK)
        layoutParams = LinearLayout.LayoutParams(WRAP, dp(TOUCH))
        setOnClickListener { onClick() }
    }

    private fun Button.paint(chosen: Boolean, radius: Int) {
        isSelected = chosen
        setTextColor(if (chosen) Color.WHITE else Color.BLACK)
        background = box(chosen, radius)
    }

    private fun box(filled: Boolean, radius: Int) = GradientDrawable().apply {
        setColor(if (filled) Color.BLACK else Color.WHITE)
        setStroke(dp(1), Color.BLACK)
        cornerRadius = dp(radius).toFloat()
    }

    companion object {
        const val WHITE = Color.WHITE
        private const val TOUCH = 42
        private const val FILL = LinearLayout.LayoutParams.MATCH_PARENT
        private const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT
    }
}
