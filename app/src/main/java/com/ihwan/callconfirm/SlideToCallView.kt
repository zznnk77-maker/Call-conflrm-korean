package com.ihwan.callconfirm

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/**
 * "밀어서 전화 걸기" 슬라이더.
 * 동그란 손잡이를 오른쪽 끝까지 밀면 onSlideComplete 가 호출됩니다.
 */
class SlideToCallView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onSlideComplete: (() -> Unit)? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.slider_track)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.slider_fill)
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.resources.displayMetrics.density * 1.2f
        color = context.getColor(R.color.slider_border)
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.slider_thumb)
    }
    private val thumbRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.resources.displayMetrics.density * 1f
        color = context.getColor(R.color.slider_thumb_ring)
    }
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.on_accent)
        textAlign = Paint.Align.CENTER
        textSize = resources.getDimension(R.dimen.slider_arrow_size)
        isFakeBoldText = true
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.ios_secondary)
        textAlign = Paint.Align.CENTER
        textSize = resources.getDimension(R.dimen.slider_label_size)
        isFakeBoldText = true
    }

    private val label: String = context.getString(R.string.slider_label)
    private val arrow: String = context.getString(R.string.slider_arrow)

    private var progress = 0f
    private var dragging = false
    private var completed = false
    private var startX = 0f
    private var startProgress = 0f
    private val rect = RectF()

    fun reset() {
        progress = 0f
        dragging = false
        completed = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val radius = h / 2f
        val travel = (w - h).coerceAtLeast(1f)

        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, radius, radius, trackPaint)

        if (progress > 0f) {
            val fillWidth = h + travel * progress
            rect.set(0f, 0f, fillWidth, h)
            canvas.drawRoundRect(rect, radius, radius, fillPaint)
        }

        // 골드 헤어라인 테두리
        val strokeInset = borderPaint.strokeWidth / 2f
        rect.set(strokeInset, strokeInset, w - strokeInset, h - strokeInset)
        canvas.drawRoundRect(rect, radius - strokeInset, radius - strokeInset, borderPaint)

        val labelAlpha = ((1f - progress * 1.8f).coerceIn(0f, 1f) * 255f).toInt()
        labelPaint.alpha = labelAlpha
        val labelBaseline = h / 2f - (labelPaint.fontMetrics.ascent + labelPaint.fontMetrics.descent) / 2f
        canvas.drawText(label, w / 2f, labelBaseline, labelPaint)

        val thumbMargin = dp(4f)
        val thumbRadius = radius - thumbMargin
        val thumbCenterX = radius + travel * progress
        canvas.drawCircle(thumbCenterX, h / 2f, thumbRadius, thumbPaint)
        canvas.drawCircle(thumbCenterX, h / 2f, thumbRadius - thumbRingPaint.strokeWidth, thumbRingPaint)

        val arrowBaseline = h / 2f - (arrowPaint.fontMetrics.ascent + arrowPaint.fontMetrics.descent) / 2f
        canvas.drawText(arrow, thumbCenterX, arrowBaseline, arrowPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled || completed) return false
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return false
        val travel = (w - h).coerceAtLeast(1f)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = true
                startX = event.x
                startProgress = progress
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return false
                val next = startProgress + (event.x - startX) / travel
                progress = next.coerceIn(0f, 1f)
                invalidate()
                if (progress >= 0.97f) {
                    complete()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!dragging) return false
                dragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
                if (!completed) {
                    progress = 0f
                    invalidate()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun complete() {
        if (completed) return
        completed = true
        dragging = false
        progress = 1f
        parent?.requestDisallowInterceptTouchEvent(false)
        invalidate()
        performClick()
        onSlideComplete?.invoke()
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
