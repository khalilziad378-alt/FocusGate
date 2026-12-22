package com.focusgate.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.LinearGradient
import android.view.View
import kotlin.math.max
import kotlin.math.min

/** Compact seven-day chart backed only by locally recorded session history. */
internal class FocusWeeklyChartView(
    context: Context,
    private val items: List<FocusDailyStat>,
    private val dark: Boolean
) : View(context) {
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val axisLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        textSize = sp(11f)
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        contentDescription = "مخطط نشاط التركيز لآخر سبعة أيام: " +
            items.joinToString("، ") { item ->
                val seconds = item.elapsedSeconds.coerceAtLeast(0L)
                val hours = seconds / 3600L
                val minutes = (seconds % 3600L) / 60L
                val duration = if (hours > 0L) "$hours ساعة و$minutes دقيقة" else "$minutes دقيقة"
                "${item.dayLabel}: $duration"
            }
    }

    private fun dp(value: Float) = value * resources.displayMetrics.density
    private fun sp(value: Float) = value * resources.displayMetrics.scaledDensity

    private fun formatAxisDuration(seconds: Long): String {
        val safeSeconds = seconds.coerceAtLeast(0L)
        if (safeSeconds < 60L) return "${safeSeconds}ث"
        val hours = safeSeconds / 3600L
        val minutes = (safeSeconds % 3600L) / 60L
        return when {
            hours > 0L && minutes > 0L -> "${hours}س${minutes}د"
            hours > 0L -> "${hours}س"
            else -> "${safeSeconds / 60L}د"
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (items.isEmpty() || width <= 0 || height <= 0) return

        // Reserve a narrow gutter for explicit duration ticks; the bars remain
        // evenly spaced and the labels scale with Android's accessibility font size.
        val left = dp(46f)
        val right = width - dp(8f)
        val top = dp(8f)
        val bottom = height - dp(10f)
        val chartHeight = (bottom - top).coerceAtLeast(dp(1f))
        val maxSeconds = max(1L, items.maxOfOrNull { it.elapsedSeconds } ?: 0L)

        gridPaint.color = if (dark) 0x334D7776 else 0x558C9B93
        axisLabelPaint.color = FocusPalette.secondaryText(dark)
        for (line in 0..3) {
            val y = top + chartHeight * line / 3f
            canvas.drawLine(left, y, right, y, gridPaint)
            val tickSeconds = (maxSeconds.toDouble() * (3 - line) / 3.0).toLong()
            val baseline = y - (axisLabelPaint.ascent() + axisLabelPaint.descent()) / 2f
            canvas.drawText(formatAxisDuration(tickSeconds), left - dp(6f), baseline, axisLabelPaint)
        }

        val slotWidth = (right - left) / items.size
        val barWidth = min(dp(22f), slotWidth * 0.48f)
        items.forEachIndexed { index, item ->
            val ratio = (item.elapsedSeconds.toFloat() / maxSeconds.toFloat()).coerceIn(0f, 1f)
            val barHeight = if (item.elapsedSeconds > 0L) {
                max(dp(4f), chartHeight * ratio)
            } else dp(2f)
            val centerX = left + slotWidth * (index + 0.5f)
            rect.set(
                centerX - barWidth / 2f,
                bottom - barHeight,
                centerX + barWidth / 2f,
                bottom
            )
            val startColor = if (index == items.lastIndex) {
                FocusPalette.heroPurple(dark)
            } else {
                FocusPalette.timerStart(dark)
            }
            val endColor = if (index == items.lastIndex) {
                FocusPalette.heroTeal(dark)
            } else {
                FocusPalette.heroPurple(dark)
            }
            barPaint.shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                startColor, endColor, Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(rect, dp(7f), dp(7f), barPaint)
        }
        barPaint.shader = null
    }
}

/** Donut summary comparing completed sessions with sessions stopped early. */
internal class FocusCompletionRingView(
    context: Context,
    private val completed: Int,
    private val stoppedEarly: Int,
    private val dark: Boolean
) : View(context) {
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val segmentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val bounds = RectF()

    init {
        contentDescription = "ملخص الجلسات: ${completed.coerceAtLeast(0)} جلسة مكتملة، " +
            "${stoppedEarly.coerceAtLeast(0)} جلسة توقفت مبكرًا"
    }

    private fun dp(value: Float) = value * resources.displayMetrics.density
    private fun sp(value: Float) = value * resources.displayMetrics.scaledDensity

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = min(width, height).toFloat()
        if (side <= 0f) return

        val total = (completed.coerceAtLeast(0) + stoppedEarly.coerceAtLeast(0))
        val stroke = dp(12f)
        val radius = side * 0.37f
        val cx = width / 2f
        val cy = height / 2f
        bounds.set(cx - radius, cy - radius, cx + radius, cy + radius)

        trackPaint.color = FocusPalette.timerTrack(dark)
        trackPaint.strokeWidth = stroke
        canvas.drawArc(bounds, -90f, 360f, false, trackPaint)

        if (total > 0) {
            val completedSweep = 360f * completed.coerceAtLeast(0) / total.toFloat()
            segmentPaint.color = FocusPalette.success(dark)
            segmentPaint.strokeWidth = stroke
            canvas.drawArc(bounds, -90f, completedSweep, false, segmentPaint)

            segmentPaint.color = FocusPalette.heroCoral(dark)
            canvas.drawArc(bounds, -90f + completedSweep, 360f - completedSweep, false, segmentPaint)
        }

        val percentage = if (total > 0) {
            ((completed.coerceAtLeast(0) * 100f) / total).toInt()
        } else null
        labelPaint.color = FocusPalette.primaryText(dark)
        labelPaint.textSize = sp(20f)
        val label = percentage?.let { "$it%" } ?: "—"
        val baseline = cy - (labelPaint.ascent() + labelPaint.descent()) / 2f
        canvas.drawText(label, cx, baseline, labelPaint)
    }
}
