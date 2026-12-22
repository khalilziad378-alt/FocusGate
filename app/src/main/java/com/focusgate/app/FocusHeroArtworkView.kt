package com.focusgate.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import kotlin.math.min

/**
 * Lightweight, mode-specific hero illustration drawn with Canvas.
 * Uses gradients and vector geometry instead of bitmap assets or animation,
 * keeping the main screen expressive without adding memory or startup cost.
 */
internal class FocusHeroArtworkView(context: Context) : View(context) {
    var mode: String = MODE_STUDY
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val bounds = RectF()

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or ((alpha.coerceIn(0, 255)) shl 24)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        // Draw in a fixed 120-unit design space and scale uniformly to any density.
        val scale = min(width / 120f, height / 120f)
        if (scale <= 0f) return
        val saved = canvas.save()
        canvas.translate((width - 120f * scale) / 2f, (height - 120f * scale) / 2f)
        canvas.scale(scale, scale)

        val dark = ThemeMode.isDark(context)
        val primary = when (mode) {
            MODE_BLOCK -> FocusPalette.blockingMode(dark)
            MODE_COMMIT -> FocusPalette.commitmentMode(dark)
            else -> FocusPalette.heroTeal(dark)
        }
        val secondary = if (mode == MODE_BLOCK) FocusPalette.heroTeal(dark)
            else FocusPalette.heroPurple(dark)
        val tertiary = if (mode == MODE_COMMIT) FocusPalette.heroPurple(dark)
            else FocusPalette.heroCoral(dark)

        // Ambient glow and a subtle perspective base give the icon depth.
        fill.shader = RadialGradient(
            60f, 55f, 61f,
            intArrayOf(withAlpha(primary, if (dark) 78 else 48),
                withAlpha(secondary, if (dark) 42 else 28), 0x00000000),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(60f, 55f, 61f, fill)
        fill.shader = null
        fill.color = withAlpha(FocusPalette.border(dark), 130)
        canvas.drawOval(22f, 101f, 98f, 113f, fill)

        stroke.color = withAlpha(primary, if (dark) 120 else 90)
        stroke.strokeWidth = 1.5f
        canvas.save()
        canvas.rotate(-18f, 60f, 59f)
        canvas.drawOval(15f, 34f, 105f, 84f, stroke)
        canvas.restore()

        when (mode) {
            MODE_BLOCK -> drawShield(canvas, primary, secondary)
            MODE_COMMIT -> drawLock(canvas, primary, secondary, tertiary)
            else -> drawTimer(canvas, primary, secondary)
        }

        // Small highlights stay outside the main silhouette and remain static.
        fill.shader = RadialGradient(
            91f, 26f, 11f,
            intArrayOf(0xFFFFFFFF.toInt(), withAlpha(primary, 210), withAlpha(primary, 0)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(91f, 26f, 11f, fill)
        fill.shader = null
        fill.color = secondary
        canvas.drawCircle(21f, 57f, 2.4f, fill)
        canvas.drawCircle(99f, 72f, 2.8f, fill)
        fill.color = 0xCCFFFFFF.toInt()
        canvas.drawCircle(31f, 28f, 1.8f, fill)

        canvas.restoreToCount(saved)
    }

    private fun drawTimer(canvas: Canvas, primary: Int, secondary: Int) {
        bounds.set(30f, 27f, 90f, 87f)
        fill.shader = RadialGradient(
            43f, 39f, 56f,
            intArrayOf(
                FocusPalette.surface(ThemeMode.isDark(context)),
                FocusPalette.accentSurface(ThemeMode.isDark(context)),
                primary,
                FocusPalette.primaryButton(ThemeMode.isDark(context))
            ),
            floatArrayOf(0f, 0.28f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(60f, 57f, 29f, fill)
        fill.shader = null

        stroke.color = withAlpha(0xFFFFFFFF.toInt(), 185)
        stroke.strokeWidth = 2f
        canvas.drawCircle(60f, 57f, 29f, stroke)

        stroke.color = FocusPalette.border(ThemeMode.isDark(context))
        stroke.strokeWidth = 4f
        canvas.drawArc(bounds, -90f, 360f, false, stroke)
        stroke.shader = LinearGradient(31f, 27f, 89f, 88f,
            intArrayOf(primary, secondary), null, Shader.TileMode.CLAMP)
        stroke.strokeWidth = 5f
        canvas.drawArc(bounds, -90f, 292f, false, stroke)
        stroke.shader = null

        // Clock hands and center pin.
        stroke.color = FocusPalette.primaryText(ThemeMode.isDark(context))
        stroke.strokeWidth = 3.6f
        canvas.drawLine(60f, 57f, 60f, 39f, stroke)
        canvas.drawLine(60f, 57f, 73f, 64f, stroke)
        fill.color = secondary
        canvas.drawCircle(60f, 57f, 3.4f, fill)

        // Raised crown and side button.
        fill.shader = LinearGradient(51f, 17f, 69f, 27f,
            intArrayOf(primary, secondary), null, Shader.TileMode.CLAMP)
        bounds.set(54f, 16f, 66f, 30f)
        canvas.drawRoundRect(bounds, 4f, 4f, fill)
        fill.shader = null
        fill.color = primary
        bounds.set(86f, 47f, 94f, 59f)
        canvas.drawRoundRect(bounds, 4f, 4f, fill)
    }

    private fun drawShield(canvas: Canvas, primary: Int, secondary: Int) {
        val shield = Path().apply {
            moveTo(60f, 14f)
            lineTo(94f, 27f)
            lineTo(91f, 56f)
            cubicTo(89f, 76f, 76f, 91f, 60f, 101f)
            cubicTo(44f, 91f, 31f, 76f, 29f, 56f)
            lineTo(26f, 27f)
            close()
        }
        fill.shader = LinearGradient(28f, 18f, 94f, 101f,
            intArrayOf(primary, primary, secondary), null, Shader.TileMode.CLAMP)
        canvas.drawPath(shield, fill)
        fill.shader = null

        stroke.color = withAlpha(0xFFFFFFFF.toInt(), 200)
        stroke.strokeWidth = 2f
        canvas.drawPath(shield, stroke)

        val inner = Path().apply {
            moveTo(60f, 26f)
            lineTo(82f, 34f)
            lineTo(80f, 55f)
            cubicTo(78f, 70f, 69f, 81f, 60f, 87f)
            cubicTo(51f, 81f, 42f, 70f, 40f, 55f)
            lineTo(38f, 34f)
            close()
        }
        stroke.color = withAlpha(0xFFFFFFFF.toInt(), 115)
        stroke.strokeWidth = 1.6f
        canvas.drawPath(inner, stroke)

        val check = Path().apply {
            moveTo(44f, 57f)
            lineTo(55f, 68f)
            lineTo(77f, 44f)
        }
        stroke.color = 0xFFFFFFFF.toInt()
        stroke.strokeWidth = 7f
        canvas.drawPath(check, stroke)
    }

    private fun drawLock(canvas: Canvas, primary: Int, secondary: Int, warm: Int) {
        val shackle = Path().apply {
            moveTo(41f, 56f)
            lineTo(41f, 43f)
            cubicTo(41f, 19f, 79f, 19f, 79f, 43f)
            lineTo(79f, 56f)
        }
        stroke.shader = LinearGradient(39f, 22f, 82f, 60f,
            intArrayOf(FocusPalette.accentSurface(ThemeMode.isDark(context)), primary, secondary), null, Shader.TileMode.CLAMP)
        stroke.strokeWidth = 9f
        canvas.drawPath(shackle, stroke)
        stroke.shader = null
        stroke.color = withAlpha(0xFFFFFFFF.toInt(), 190)
        stroke.strokeWidth = 2f
        canvas.drawPath(shackle, stroke)

        bounds.set(28f, 51f, 92f, 101f)
        fill.shader = LinearGradient(28f, 51f, 92f, 101f,
            intArrayOf(warm, secondary), null, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(bounds, 11f, 11f, fill)
        fill.shader = null

        bounds.set(32f, 55f, 88f, 63f)
        fill.color = withAlpha(0xFFFFFFFF.toInt(), 80)
        canvas.drawRoundRect(bounds, 4f, 4f, fill)

        fill.color = FocusPalette.primaryText(ThemeMode.isDark(context))
        canvas.drawCircle(60f, 75f, 6f, fill)
        bounds.set(57f, 78f, 63f, 91f)
        canvas.drawRoundRect(bounds, 3f, 3f, fill)
    }

    companion object {
        private const val MODE_STUDY = "study"
        private const val MODE_BLOCK = "determined"
        private const val MODE_COMMIT = "strict"
    }
}
