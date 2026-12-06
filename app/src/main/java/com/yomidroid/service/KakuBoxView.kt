package com.yomidroid.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Point
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import kotlin.math.hypot

/**
 * Kaku-style capture box. Drag the middle to move it, drag an edge or corner to resize it,
 * double-tap to read the text inside. With instant mode on, letting go after moving or
 * resizing a small box reads it straight away.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class KakuBoxView(
    context: Context,
    private val wm: WindowManager,
    val lp: WindowManager.LayoutParams,
    private val screenSize: () -> Point,
    private val directionMode: () -> Int,
    private val instantMode: () -> Boolean,
    private val onOcr: (rect: Rect, vertical: Boolean) -> Unit,
    private val onGeometryChanged: (x: Int, y: Int, w: Int, h: Int) -> Unit
) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private val minPx = (44 * density).toInt()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val border = GradientDrawable()
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC2196F3.toInt() }
    private var busy = false

    private var downRawX = 0f
    private var downRawY = 0f
    private var startX = 0
    private var startY = 0
    private var startW = 0
    private var startH = 0
    private var mask = 0
    private var moved = false

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true
        override fun onDoubleTap(e: MotionEvent): Boolean {
            requestOcr()
            return true
        }
    })

    init {
        setWillNotDraw(false)
        applyBorder()
        background = border
    }

    private fun applyBorder() {
        border.setColor(if (busy) 0x22FF9800 else 0x112196F3)
        border.setStroke((2 * density).toInt().coerceAtLeast(1), if (busy) 0xDDFF9800.toInt() else 0xCC2196F3.toInt())
    }

    fun setBusy(value: Boolean) {
        busy = value
        applyBorder()
        handlePaint.color = if (busy) 0xDDFF9800.toInt() else 0xCC2196F3.toInt()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = 5 * density
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawCircle(r, r, r, handlePaint)
        canvas.drawCircle(w - r, r, r, handlePaint)
        canvas.drawCircle(r, h - r, r, handlePaint)
        canvas.drawCircle(w - r, h - r, r, handlePaint)
    }

    private fun screenRect(): Rect {
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        return Rect(loc[0], loc[1], loc[0] + width, loc[1] + height)
    }

    private fun isVertical(w: Int, h: Int): Boolean = when (directionMode()) {
        1 -> false
        2 -> true
        else -> w < h
    }

    fun requestOcr() {
        if (busy) return
        val r = screenRect()
        onOcr(r, isVertical(r.width(), r.height()))
    }

    private fun hitMask(x: Float, y: Float): Int {
        val e = minOf(28 * density, width / 3f, height / 3f)
        var m = 0
        if (x < e) m = m or 1
        if (x > width - e) m = m or 4
        if (y < e) m = m or 2
        if (y > height - e) m = m or 8
        return m
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        gestures.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                startX = lp.x
                startY = lp.y
                startW = width
                startH = height
                mask = hitMask(event.x, event.y)
                moved = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = (event.rawX - downRawX).toInt()
                val dy = (event.rawY - downRawY).toInt()
                if (!moved && hypot(dx.toFloat(), dy.toFloat()) < slop) return true
                moved = true
                val screen = screenSize()
                var left = startX
                var top = startY
                var right = startX + startW
                var bottom = startY + startH
                if (mask == 0) {
                    left = (startX + dx).coerceIn(0, (screen.x - startW).coerceAtLeast(0))
                    top = (startY + dy).coerceIn(0, (screen.y - startH).coerceAtLeast(0))
                    right = left + startW
                    bottom = top + startH
                } else {
                    if (mask and 1 != 0) left = (startX + dx).coerceIn(0, right - minPx)
                    if (mask and 4 != 0) right = (startX + startW + dx).coerceIn(left + minPx, screen.x)
                    if (mask and 2 != 0) top = (startY + dy).coerceIn(0, bottom - minPx)
                    if (mask and 8 != 0) bottom = (startY + startH + dy).coerceIn(top + minPx, screen.y)
                }
                lp.x = left
                lp.y = top
                lp.width = right - left
                lp.height = bottom - top
                try {
                    wm.updateViewLayout(this, lp)
                } catch (_: Exception) {
                }
            }
            MotionEvent.ACTION_UP -> {
                if (moved) {
                    onGeometryChanged(lp.x, lp.y, lp.width, lp.height)
                    // Kaku's instant mode: a small (thin) box reads as soon as you let go.
                    val small = lp.width <= minPx * 3 || lp.height <= minPx * 3
                    if (instantMode() && small) requestOcr()
                }
            }
        }
        return true
    }
}
