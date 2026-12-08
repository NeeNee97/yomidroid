package com.yomidroid.service

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.view.Gravity
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** ScrollView that never grows taller than [maxHeightPx]. */
private class CappedScrollView(context: Context, private val maxHeightPx: Int) : ScrollView(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val capped = View.MeasureSpec.makeMeasureSpec(maxHeightPx, View.MeasureSpec.AT_MOST)
        super.onMeasure(widthMeasureSpec, capped)
    }
}

/**
 * Kaku-style output panel: all collected text as one line. Tap a character to look up from there
 * forward (the popup is Yomidroid's); long-press for swap / delete choices; Copy, Translate,
 * Edit, + (collect more text) and ✕ (close and forget) are in the top bar.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class KakuTextPanel(
    context: Context,
    private val lines: List<String>,
    private val alternatives: List<List<List<String>>?>,
    maxHeightPx: Int,
    private val onChar: (line: Int, index: Int) -> Unit,
    private val onSwap: (line: Int, index: Int, ch: String) -> Unit,
    private val onDelete: (line: Int, index: Int) -> Unit,
    private val onCursor: (offset: Int) -> Unit,
    private val onEdit: () -> Unit,
    private val onTranslate: (text: String) -> Unit,
    private val onAdd: () -> Unit,
    private val onStripShown: () -> Unit,
    private val onClose: () -> Unit
) : LinearLayout(context) {

    private val density = resources.displayMetrics.density
    private val shown = lines.joinToString("")
    private val body = TextView(context)
    private var strip: HorizontalScrollView? = null

    /** (offset in shown text, line, index in line) for a touch, or null when empty. */
    private fun locate(e: MotionEvent): Triple<Int, Int, Int>? {
        if (shown.isEmpty()) return null
        val offset = body.getOffsetForPosition(e.x, e.y).coerceIn(0, shown.length - 1)
        var base = 0
        for ((i, l) in lines.withIndex()) {
            if (offset < base + l.length) return Triple(offset, i, offset - base)
            base += l.length
        }
        return null
    }

    private fun showStrip(offset: Int, line: Int, index: Int, alts: List<String>) {
        removeStrip()
        onCursor(offset + 1)
        val row = LinearLayout(context).apply { orientation = HORIZONTAL }
        fun chip(label: String, color: Int, action: () -> Unit) {
            val c = TextView(context).apply {
                text = label
                textSize = 22f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                val p = (10 * density).toInt()
                setPadding(p, p / 2, p, p / 2)
                minWidth = (44 * density).toInt()
                background = GradientDrawable().apply {
                    setColor(color)
                    cornerRadius = 8 * density
                }
                val lp = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
                lp.rightMargin = (6 * density).toInt()
                layoutParams = lp
                setOnClickListener { removeStrip(); action() }
            }
            row.addView(c)
        }
        chip("🗑", 0x88C62828.toInt()) { onCursor(offset); onDelete(line, index) }
        for (a in alts) chip(a, 0x662196F3) { onSwap(line, index, a) }
        val sv = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
        strip = sv
        addView(sv, 1, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = (4 * density).toInt()
            bottomMargin = (4 * density).toInt()
        })
        onStripShown()
    }

    private fun removeStrip() {
        strip?.let { removeView(it) }
        strip = null
    }

    init {
        orientation = VERTICAL
        background = GradientDrawable().apply {
            setColor(0xEE1B1F27.toInt())
            cornerRadius = 14 * density
            setStroke((1 * density).toInt().coerceAtLeast(1), 0x552196F3)
        }
        val pad = (10 * density).toInt()
        setPadding(pad, pad / 2, pad, pad)

        val bar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.END
        }
        bar.addView(button("+") { onAdd() })
        bar.addView(button("Translate") { copy(false); onTranslate(shown) })
        bar.addView(button("Copy") { copy(true) })
        bar.addView(button("Edit") { onEdit() })
        bar.addView(button("✕") { onClose() })
        addView(bar)

        body.apply {
            setTextColor(Color.WHITE)
            textSize = 24f
            typeface = Typeface.DEFAULT
            setPadding(pad / 2, pad / 2, pad / 2, pad / 2)
            text = shown
            setLineSpacing(0f, 1.15f)
        }
        val tap = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                removeStrip()
                val pos = locate(e) ?: return true
                highlight(pos.first, 1)
                onChar(pos.second, pos.third)
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                val pos = locate(e) ?: return
                val alts = alternatives.getOrNull(pos.second)?.getOrNull(pos.third) ?: emptyList()
                highlight(pos.first, 1)
                showStrip(pos.first, pos.second, pos.third, alts)
            }
        })
        body.setOnTouchListener { _, ev ->
            tap.onTouchEvent(ev)
            true
        }
        val scroll = CappedScrollView(context, maxHeightPx)
        scroll.addView(body)
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun button(label: String, action: () -> Unit): TextView = TextView(context).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 14f
        gravity = Gravity.CENTER
        val h = (8 * density).toInt()
        setPadding((11 * density).toInt(), h, (11 * density).toInt(), h)
        background = GradientDrawable().apply {
            setColor(0x442196F3)
            cornerRadius = 8 * density
        }
        val lp = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        lp.leftMargin = (6 * density).toInt()
        layoutParams = lp
        setOnClickListener { action() }
    }

    private fun copy(toast: Boolean) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Yomidroid", shown))
        if (toast) Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
    }

    private fun highlight(start: Int, length: Int) {
        val s = SpannableString(shown)
        val end = (start + length).coerceAtMost(shown.length)
        if (start in 0 until end) {
            s.setSpan(BackgroundColorSpan(0x88FFC107.toInt()), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        body.text = s
    }

    /** Marks the dictionary match; [unifiedIndex] is an offset into the single-line text. */
    fun highlightUnified(unifiedIndex: Int, length: Int) = highlight(unifiedIndex, length)
}
