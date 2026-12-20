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
 * Lightweight timer dial drawn with Canvas.
 * Uses the shared FocusGate palette and avoids bitmap assets or continuous animation.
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

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val facePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds = RectF()

    private fun dp(value: Float) = value * resources.displayMetrics.density

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or ((alpha.coerceIn(0, 255)) shl 24)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = min(width, height).toFloat()
        if (side <= 0f) return

        val cx = width / 2f
        val cy = height / 2f
        val dark = ThemeMode.isDark(context)
        val start = if (isRestPhase) FocusPalette.heroCoral(dark) else FocusPalette.timerStart(dark)
        val end = if (isRestPhase) FocusPalette.warning(dark) else FocusPalette.timerEnd(dark)
        val outerRadius = side * 0.47f
        val radius = side * 0.385f
        val stroke = dp(13f)

        // A restrained ambient tint gives the dial depth without a heavy neon halo.
        haloPaint.shader = RadialGradient(
            cx - outerRadius * 0.20f,
            cy - outerRadius * 0.22f,
            outerRadius * 1.32f,
            intArrayOf(
                withAlpha(start, if (dark) 68 else 42),
                withAlpha(end, if (dark) 30 else 18),
                withAlpha(FocusPalette.background(dark), 0)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, outerRadius, haloPaint)
        haloPaint.shader = null

        // Outer edge and progress track.
        trackPaint.color = withAlpha(FocusPalette.timerTick(dark), if (dark) 110 else 100)
        trackPaint.strokeWidth = dp(1.2f)
        canvas.drawCircle(cx, cy, outerRadius - dp(1f), trackPaint)

        trackPaint.color = FocusPalette.timerTrack(dark)
        trackPaint.strokeWidth = stroke
        canvas.drawCircle(cx, cy, radius, trackPaint)

        // The progress arc transitions between the theme's two semantic accents.
        arcPaint.strokeWidth = stroke
        arcPaint.shader = android.graphics.SweepGradient(
            cx,
            cy,
            intArrayOf(start, end, start),
            floatArrayOf(0f, 0.72f, 1f)
        )
        bounds.set(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawArc(bounds, -90f, 360f * progress, false, arcPaint)
        arcPaint.shader = null

        // Soft, calm dial face.
        facePaint.shader = RadialGradient(
            cx - radius * 0.20f,
            cy - radius * 0.28f,
            radius * 1.24f,
            intArrayOf(
                FocusPalette.surface(dark),
                FocusPalette.timerFace(dark),
                FocusPalette.background(dark)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius - stroke * 0.98f, facePaint)
        facePaint.shader = null

        // Small calibration marks remain subtle in both appearances.
        detailPaint.color = withAlpha(FocusPalette.timerTick(dark), if (dark) 180 else 170)
        detailPaint.strokeWidth = dp(1.25f)
        for (index in 0 until 36) {
            val angle = Math.toRadians((index * 10 - 90).toDouble())
            val outer = radius + stroke * 0.76f
            val inner = if (index % 3 == 0) outer - dp(5f) else outer - dp(2.5f)
            val x1 = cx + cos(angle).toFloat() * inner
            val y1 = cy + sin(angle).toFloat() * inner
            val x2 = cx + cos(angle).toFloat() * outer
            val y2 = cy + sin(angle).toFloat() * outer
            canvas.drawLine(x1, y1, x2, y2, detailPaint)
        }

        // The progress marker is small and legible; no animated glow is required.
        if (progress > 0f) {
            val angle = Math.toRadians((-90f + 360f * progress).toDouble())
            val dotX = cx + cos(angle).toFloat() * radius
            val dotY = cy + sin(angle).toFloat() * radius
            detailPaint.color = 0xFFFFFFFF.toInt()
            canvas.drawCircle(dotX, dotY, stroke * 0.43f, detailPaint)
            detailPaint.color = start
            canvas.drawCircle(dotX, dotY, stroke * 0.23f, detailPaint)
        }

        // A tiny highlight adds a glass-like finish without excessive shine.
        detailPaint.color = withAlpha(0xFFFFFFFF.toInt(), if (dark) 75 else 125)
        canvas.drawCircle(cx - radius * 0.25f, cy - radius * 0.33f, dp(2f), detailPaint)
    }
}
