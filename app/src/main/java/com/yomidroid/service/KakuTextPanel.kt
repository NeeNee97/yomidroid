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
 * Kaku-style output panel: all recognized text in one place. Tap a character to look up from
 * there forward (the popup is Yomidroid's), Copy copies the text, Edit lets you correct it.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class KakuTextPanel(
    context: Context,
    private val lines: List<String>,
    maxHeightPx: Int,
    private val onChar: (line: Int, index: Int) -> Unit,
    private val onEdit: () -> Unit,
    private val onClose: () -> Unit
) : LinearLayout(context) {

    private val density = resources.displayMetrics.density
    private val shown = lines.joinToString("\n")
    private val body = TextView(context)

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
        bar.addView(button("Copy") { copy() })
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
                if (shown.isEmpty()) return true
                val offset = body.getOffsetForPosition(e.x, e.y).coerceIn(0, shown.length - 1)
                if (shown[offset] == '\n') return true
                var line = 0
                var base = 0
                for ((i, l) in lines.withIndex()) {
                    if (offset <= base + l.length - 1) {
                        line = i
                        break
                    }
                    base += l.length + 1
                    line = i
                }
                highlight(offset, 1)
                onChar(line, offset - base)
                return true
            }
        })
        body.setOnTouchListener { _, ev ->
            tap.onTouchEvent(ev)
            false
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
        setPadding((14 * density).toInt(), h, (14 * density).toInt(), h)
        background = GradientDrawable().apply {
            setColor(0x442196F3)
            cornerRadius = 8 * density
        }
        val lp = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        lp.leftMargin = (6 * density).toInt()
        layoutParams = lp
        setOnClickListener { action() }
    }

    private fun copy() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Yomidroid", lines.joinToString("")))
        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
    }

    private fun highlight(start: Int, length: Int) {
        val s = SpannableString(shown)
        val end = (start + length).coerceAtMost(shown.length)
        if (start in 0 until end) {
            s.setSpan(BackgroundColorSpan(0x88FFC107.toInt()), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        body.text = s
    }

    /** Marks the dictionary match: [unifiedIndex] counts characters without line breaks. */
    fun highlightUnified(unifiedIndex: Int, length: Int) {
        var remaining = unifiedIndex
        var offset = 0
        for (l in lines) {
            if (remaining < l.length) {
                offset += remaining
                break
            }
            remaining -= l.length
            offset += l.length + 1
        }
        var end = offset
        var left = length
        var pos = offset
        while (left > 0 && pos < shown.length) {
            if (shown[pos] != '\n') left--
            pos++
            end = pos
        }
        highlight(offset, end - offset)
    }
}
