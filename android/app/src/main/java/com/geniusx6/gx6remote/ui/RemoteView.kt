// GX6 Remote — remote screen canvas + touch modes (Android)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
package com.geniusx6.gx6remote.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.abs
import com.geniusx6.gx6remote.device.VideoScale

enum class TouchMode { DIRECT, TRACKPAD, SCROLL }

class RemoteView(context: Context) : View(context) {
    var mode: TouchMode = TouchMode.DIRECT
    var onInput: ((org.json.JSONObject) -> Unit)? = null
    var smooth = true
    var videoScale: VideoScale = VideoScale.FIT

    private var bitmap: Bitmap? = null
    private var bmpW = 0; private var bmpH = 0
    private var zoom = 1f; private var panX = 0f; private var panY = 0f
    private var cursorX = 0.5f; private var cursorY = 0.5f
    private var dragging = false
    private var lastX = 0f; private var lastY = 0f
    private var downAt = 0L; private var downX = 0f; private var downY = 0f
    private var moved = false
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 122, 26); style = Paint.Style.STROKE; strokeWidth = 3f }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(160, 170, 190); textSize = 42f; textAlign = Paint.Align.CENTER }

    private val scaleDetector = ScaleGestureDetector(context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                val old = zoom
                zoom = (zoom * d.scaleFactor).coerceIn(1f, 5f)
                if (zoom == 1f) { panX = 0f; panY = 0f }
                else {
                    // Zoom around the pinch focal point: pan follows fingers.
                    val ratio = zoom / old
                    panX = d.focusX - width / 2f - (d.focusX - width / 2f - panX) * ratio
                    panY = d.focusY - height / 2f - (d.focusY - height / 2f - panY) * ratio
                    clampPan()
                }
                invalidate(); return true
            }
        })
    private val gesture = GestureDetector(context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (zoom > 1.05f) resetZoom() else {
                    zoom = 2.5f
                    panX = (width / 2f - e.x) * 1.5f
                    panY = (height / 2f - e.y) * 1.5f
                    clampPan(); invalidate()
                }
                return true
            }
            override fun onLongPress(e: MotionEvent) {
                val (x, y) = toNorm(e.x, e.y)
                if (mode == TouchMode.DIRECT) click("right", x, y)
                else click("right", cursorX, cursorY)
            }
        })

    fun showFrame(jpeg: ByteArray) {
        val bmp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: return
        post {
            if (bitmap !== bmp) bitmap?.recycle(); bitmap = bmp; bmpW = bmp.width; bmpH = bmp.height
            paint.isFilterBitmap = smooth; invalidate()
        }
    }

    fun currentBitmap(): Bitmap? = bitmap
    fun restoreBitmap(b: Bitmap) { bitmap = b; bmpW = b.width; bmpH = b.height; invalidate() }
    fun resetZoom() { zoom = 1f; panX = 0f; panY = 0f; invalidate() }
    fun cursor(): Pair<Float, Float> = cursorX to cursorY

    private fun frameRect(): RectF {
        if (bmpW == 0) return RectF(0f, 0f, width.toFloat(), height.toFloat())
        val base = if (videoScale == VideoScale.FILL_CROP)
            maxOf(width.toFloat() / bmpW, height.toFloat() / bmpH)
        else minOf(width.toFloat() / bmpW, height.toFloat() / bmpH)
        val scale = base * zoom
        val w = bmpW * scale; val h = bmpH * scale
        val left = (width - w) / 2 + panX; val top = (height - h) / 2 + panY
        return RectF(left, top, left + w, top + h)
    }

    /** Keep the zoomed image covering/near the viewport — no lost panning. */
    fun clampPan() {
        if (bmpW == 0 || zoom <= 1f) { if (zoom <= 1f) { panX = 0f; panY = 0f }; return }
        val r = frameRect()
        val maxPanX = maxOf(0f, (r.width() - width) / 2f)
        val maxPanY = maxOf(0f, (r.height() - height) / 2f)
        panX = panX.coerceIn(-maxPanX, maxPanX)
        panY = panY.coerceIn(-maxPanY, maxPanY)
    }

    /** When zoomed, pan follows the cursor so it never leaves the screen. */
    private fun followCursor() {
        if (zoom <= 1.05f) return
        val r = frameRect()
        val cx = r.left + cursorX * r.width(); val cy = r.top + cursorY * r.height()
        val margin = 60f
        if (cx < margin) panX += margin - cx
        if (cx > width - margin) panX -= cx - (width - margin)
        if (cy < margin) panY += margin - cy
        if (cy > height - margin) panY -= cy - (height - margin)
        clampPan()
    }

    private fun toNorm(px: Float, py: Float): Pair<Float, Float> {
        val r = frameRect()
        return ((px - r.left) / r.width()).coerceIn(0f, 1f) to
               ((py - r.top) / r.height()).coerceIn(0f, 1f)
    }

    private fun emit(event: org.json.JSONObject) { onInput?.invoke(event) }
    private fun move(x: Float, y: Float) {
        cursorX = x; cursorY = y
        emit(org.json.JSONObject().put("kind", "mouse_move")
            .put("x", x.toDouble()).put("y", y.toDouble()))
        followCursor(); invalidate()
    }
    fun click(button: String, x: Float = cursorX, y: Float = cursorY) {
        emit(org.json.JSONObject().put("kind", "mouse_button").put("button", button)
            .put("down", true).put("x", x.toDouble()).put("y", y.toDouble()))
        emit(org.json.JSONObject().put("kind", "mouse_button").put("button", button)
            .put("down", false).put("x", x.toDouble()).put("y", y.toDouble()))
    }
    fun wheel(dy: Int) = emit(org.json.JSONObject().put("kind", "wheel").put("dx", 0).put("dy", dy))

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.rgb(5, 7, 12))
        val bmp = bitmap
        if (bmp == null) {
            canvas.drawText("Waiting for screen…", width / 2f, height / 2f, textPaint)
            return
        }
        val r = frameRect()
        canvas.drawBitmap(bmp, null, r, paint)
        // Cursor marker (trackpad mode + after direct touches)
        val cx = r.left + cursorX * r.width(); val cy = r.top + cursorY * r.height()
        canvas.drawCircle(cx, cy, 14f, cursorPaint)
        canvas.drawLine(cx - 22f, cy, cx + 22f, cy, cursorPaint)
        canvas.drawLine(cx, cy - 22f, cx, cy + 22f, cursorPaint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(e)
        gesture.onTouchEvent(e)
        if (e.pointerCount > 1) {
            // Pinch = zoom (above). Two-finger drag: pan when zoomed,
            // scroll wheel when at 1x.
            val cx = (e.getX(0) + e.getX(1)) / 2f
            val cy = (e.getY(0) + e.getY(1)) / 2f
            if (e.actionMasked == MotionEvent.ACTION_MOVE) {
                if (zoom > 1.05f) {
                    panX += cx - lastX; panY += cy - lastY; clampPan(); invalidate()
                } else {
                    val dy = cy - lastY
                    if (abs(dy) > 24f) { wheel(if (dy > 0) -1 else 1) }
                }
            }
            lastX = cx; lastY = cy
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downAt = System.currentTimeMillis(); downX = e.x; downY = e.y
                lastX = e.x; lastY = e.y; moved = false
                if (mode == TouchMode.DIRECT) {
                    val (x, y) = toNorm(e.x, e.y); move(x, y)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - lastX; val dy = e.y - lastY
                if (abs(e.x - downX) + abs(e.y - downY) > 18f) moved = true
                when (mode) {
                    TouchMode.DIRECT -> {
                        val (x, y) = toNorm(e.x, e.y)
                        if (moved && !dragging) {
                            dragging = true
                            emit(org.json.JSONObject().put("kind", "mouse_button")
                                .put("button", "left").put("down", true)
                                .put("x", x.toDouble()).put("y", y.toDouble()))
                        }
                        move(x, y)
                    }
                    TouchMode.TRACKPAD -> {
                        val r = frameRect()
                        move((cursorX + dx * 1.6f / r.width()).coerceIn(0f, 1f),
                             (cursorY + dy * 1.6f / r.height()).coerceIn(0f, 1f))
                    }
                    TouchMode.SCROLL -> if (abs(dy) > 20f) {
                        wheel(if (dy > 0) -1 else 1)
                    } else return true
                }
                lastX = e.x; lastY = e.y
            }
            MotionEvent.ACTION_UP -> {
                val quick = System.currentTimeMillis() - downAt < 300
                when {
                    dragging -> {
                        dragging = false
                        emit(org.json.JSONObject().put("kind", "mouse_button")
                            .put("button", "left").put("down", false)
                            .put("x", cursorX.toDouble()).put("y", cursorY.toDouble()))
                    }
                    quick && !moved && mode == TouchMode.DIRECT -> {
                        val (x, y) = toNorm(e.x, e.y); click("left", x, y)
                    }
                    quick && !moved && mode == TouchMode.TRACKPAD -> click("left")
                }
            }
            MotionEvent.ACTION_CANCEL -> if (dragging) {
                dragging = false
                emit(org.json.JSONObject().put("kind", "mouse_button")
                    .put("button", "left").put("down", false))
            }
        }
        return true
    }
}
