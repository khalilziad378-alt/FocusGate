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
 * Lightweight custom-drawn timer dial. It uses native Canvas primitives rather
 * than image assets or a 3D engine, so the visual remains inexpensive on older phones.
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
        color = 0x554C756E
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x1830403D
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFFFFFF.toInt()
    }
    private val bounds = RectF()

    private fun dp(value: Float) = value * resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = min(width, height).toFloat()
        if (side <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        val outerRadius = side * 0.47f
        val radius = side * 0.385f
        val stroke = dp(13f)

        fillPaint.shader = RadialGradient(
            cx - outerRadius * 0.22f,
            cy - outerRadius * 0.28f,
            outerRadius * 1.35f,
            intArrayOf(0xFF2B514B.toInt(), 0xFF1C3733.toInt(), 0xFF142723.toInt()),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, outerRadius, fillPaint)
        fillPaint.shader = null

        val darkAppearance = ThemeMode.isDark(context)
        trackPaint.color = if (darkAppearance) 0x664C756E else 0x557F9F98
        innerPaint.color = if (darkAppearance) 0x1830403D else 0x18FFFFFF
        trackPaint.strokeWidth = stroke
        canvas.drawCircle(cx, cy, radius, trackPaint)

        val colors = if (isRestPhase) {
            intArrayOf(0xFFFFD08A.toInt(), 0xFFFFA85B.toInt(), 0xFFFFD08A.toInt())
        } else {
            intArrayOf(0xFF8FCBC4.toInt(), 0xFF369B90.toInt(), 0xFFB6E0DB.toInt())
        }
        arcPaint.strokeWidth = stroke
        arcPaint.shader = android.graphics.SweepGradient(cx, cy, colors, null)
        bounds.set(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawArc(bounds, -90f, 360f * progress, false, arcPaint)
        arcPaint.shader = null

        canvas.drawCircle(cx, cy, radius - stroke * 1.05f, innerPaint)

        if (progress > 0f) {
            val angle = Math.toRadians((-90f + 360f * progress).toDouble())
            val dotX = cx + cos(angle).toFloat() * radius
            val dotY = cy + sin(angle).toFloat() * radius
            canvas.drawCircle(dotX, dotY, stroke * 0.42f, dotPaint)
        }
    }
}
