package com.qcleaner

import android.content.Context
import android.graphics.Matrix
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.ImageView
import kotlin.math.abs

class ZoomImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : ImageView(context, attrs, defStyleAttr) {
    private val baseMatrix = Matrix()
    private val workingMatrix = Matrix()
    private var zoom = 1f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val oldZoom = zoom
            zoom = (zoom * detector.scaleFactor).coerceIn(1f, 4f)
            val actualFactor = zoom / oldZoom
            if (abs(actualFactor - 1f) > 0.0001f) {
                workingMatrix.postScale(actualFactor, actualFactor, detector.focusX, detector.focusY)
                imageMatrix = workingMatrix
            }
            if (zoom <= 1.01f) resetZoom()
            return true
        }
    })

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(event: MotionEvent): Boolean = true

        override fun onDoubleTap(event: MotionEvent): Boolean {
            if (zoom > 1.01f) {
                resetZoom()
            } else {
                zoom = 2f
                workingMatrix.set(baseMatrix)
                workingMatrix.postScale(zoom, zoom, width / 2f, height / 2f)
                imageMatrix = workingMatrix
            }
            return true
        }
    })

    init {
        scaleType = ScaleType.MATRIX
        isClickable = true
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        fitImage()
    }

    override fun setImageDrawable(drawable: Drawable?) {
        super.setImageDrawable(drawable)
        post { fitImage() }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                lastX = event.x
                lastY = event.y
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount == 1 && !scaleDetector.isInProgress && zoom > 1.01f) {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    if (abs(dx) > 0.1f || abs(dy) > 0.1f) {
                        workingMatrix.postTranslate(dx, dy)
                        imageMatrix = workingMatrix
                        dragging = true
                    }
                    lastX = event.x
                    lastY = event.y
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (zoom <= 1.01f) resetZoom()
                dragging = false
            }
        }
        return true
    }

    private fun fitImage() {
        val drawable = drawable ?: return
        if (width <= 0 || height <= 0 || drawable.intrinsicWidth <= 0 || drawable.intrinsicHeight <= 0) return
        val scale = minOf(width.toFloat() / drawable.intrinsicWidth, height.toFloat() / drawable.intrinsicHeight)
        val left = (width - drawable.intrinsicWidth * scale) / 2f
        val top = (height - drawable.intrinsicHeight * scale) / 2f
        baseMatrix.setScale(scale, scale)
        baseMatrix.postTranslate(left, top)
        resetZoom()
    }

    private fun resetZoom() {
        zoom = 1f
        workingMatrix.set(baseMatrix)
        imageMatrix = workingMatrix
    }
}
