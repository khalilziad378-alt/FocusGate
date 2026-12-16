package com.focusgate.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * A dimensional, softly illuminated timer dial drawn entirely with Canvas.
 * Intentionally lightweight for low-memory Android devices.
 */
class FocusTimerRingView(context: Context) : View(context) {
    var progress: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    var isRestPhase: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds = RectF()

    private fun dp(value: Float) = value * resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = min(width, height).toFloat()
        if (side <= 0f) return

        val cx = width / 2f
        val cy = height / 2f
        val dark = ThemeMode.isDark(context)
        val outerRadius = side * 0.47f
        val radius = side * 0.385f
        val stroke = dp(13f)

        // Ambient halo and raised dial face.
        fillPaint.shader = RadialGradient(
            cx - outerRadius * 0.25f,
            cy - outerRadius * 0.28f,
            outerRadius * 1.35f,
            if (dark) intArrayOf(
                0xFF514A9B.toInt(), 0xFF292B60.toInt(), 0xFF171F3B.toInt()
            ) else intArrayOf(
                0xFFE5E0FF.toInt(), 0xFFB8C8ED.toInt(), 0xFF8298CC.toInt()
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, outerRadius, fillPaint)
        fillPaint.shader = null

        // Fine outer rim.
        trackPaint.color = if (dark) 0x665B6B9A else 0x8896A4D1.toInt()
        trackPaint.strokeWidth = dp(1.5f)
        canvas.drawCircle(cx, cy, outerRadius - dp(1f), trackPaint)

        trackPaint.color = if (dark) 0x887D80C0.toInt() else 0x778A8FC7
        trackPaint.strokeWidth = stroke
        canvas.drawCircle(cx, cy, radius, trackPaint)

        val colors = if (isRestPhase) {
            intArrayOf(0xFFFFD99A.toInt(), 0xFFFFA85C.toInt(), 0xFFFFE1B2.toInt())
        } else {
            intArrayOf(0xFFDAD4FF.toInt(), 0xFF8F82FF.toInt(), 0xFF65DAD1.toInt())
        }
        arcPaint.strokeWidth = stroke
        arcPaint.shader = android.graphics.SweepGradient(cx, cy, colors, null)
        bounds.set(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawArc(bounds, -90f, 360f * progress, false, arcPaint)
        arcPaint.shader = null

        // The inner face has a soft radial highlight, like a glass lens.
        innerPaint.shader = RadialGradient(
            cx - radius * 0.22f,
            cy - radius * 0.30f,
            radius * 1.22f,
            if (dark) intArrayOf(0xFF2D345B.toInt(), 0xFF1A2342.toInt(), 0xFF121A32.toInt())
            else intArrayOf(0xFFFFFFFF.toInt(), 0xFFF4F3FF.toInt(), 0xFFD7E2F5.toInt()),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius - stroke * 0.96f, innerPaint)
        innerPaint.shader = null

        // Small calibration marks make the dial feel like a real instrument.
        val tickPaint = highlightPaint
        tickPaint.color = if (dark) 0x66D4D7FF else 0x88717AA6.toInt()
        tickPaint.strokeWidth = dp(1.5f)
        for (index in 0 until 36) {
            val angle = Math.toRadians((index * 10 - 90).toDouble())
            val outer = radius + stroke * 0.76f
            val inner = if (index % 3 == 0) outer - dp(5f) else outer - dp(2.5f)
            val x1 = cx + cos(angle).toFloat() * inner
            val y1 = cy + sin(angle).toFloat() * inner
            val x2 = cx + cos(angle).toFloat() * outer
            val y2 = cy + sin(angle).toFloat() * outer
            canvas.drawLine(x1, y1, x2, y2, tickPaint)
        }

        if (progress > 0f) {
            val angle = Math.toRadians((-90f + 360f * progress).toDouble())
            val dotX = cx + cos(angle).toFloat() * radius
            val dotY = cy + sin(angle).toFloat() * radius
            highlightPaint.color = 0xFFFFFFFF.toInt()
            highlightPaint.setShadowLayer(dp(7f), 0f, 0f, if (isRestPhase) 0xFFFFB15D.toInt() else 0xFF8C82FF.toInt())
            canvas.drawCircle(dotX, dotY, stroke * 0.52f, highlightPaint)
            highlightPaint.clearShadowLayer()
        }

        // A tiny glint provides depth without any continuous animation.
        highlightPaint.color = if (dark) 0x66FFFFFF else 0x88FFFFFF.toInt()
        canvas.drawCircle(cx - radius * 0.25f, cy - radius * 0.33f, dp(2f), highlightPaint)
    }
}
