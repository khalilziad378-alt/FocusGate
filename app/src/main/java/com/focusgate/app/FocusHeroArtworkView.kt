package com.focusgate.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import kotlin.math.min

/**
 * Lightweight FocusGate portal artwork.
 * Drawn locally with Canvas; deliberately restrained for eye comfort and low-memory devices.
 */
internal class FocusHeroArtworkView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    private fun dp(value: Float) = value * resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val dark = ThemeMode.isDark(context)
        val teal = FocusPalette.heroTeal(dark)
        val purple = FocusPalette.heroPurple(dark)
        val coral = FocusPalette.heroCoral(dark)
        val save = canvas.save()
        val radius = dp(24f)

        // Warm, low-contrast card background.
        rect.set(0f, 0f, w, h)
        paint.shader = android.graphics.LinearGradient(
            0f, 0f, w, h,
            if (dark) intArrayOf(0xFF101B3A.toInt(), 0xFF18244A.toInt(), 0xFF20285A.toInt())
            else intArrayOf(0xFFE5F1FF.toInt(), 0xFFF5F8FF.toInt(), 0xFFEDEBFF.toInt()),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.shader = null

        canvas.save()
        val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.clipPath(clip)

        val cx = w * 0.68f
        val cy = h * 0.54f
        val glowRadius = min(w, h) * 0.72f
        paint.shader = RadialGradient(
            cx, cy, glowRadius,
            if (dark) intArrayOf(0x6638E5F5, 0x226C46E8, 0x00050B1B)
            else intArrayOf(0x5574C9FF, 0x226C46E8, 0x00FFFFFF),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, glowRadius, paint)
        paint.shader = null

        // Perspective platform: a subtle grounded base, not a heavy 3D object.
        paint.color = if (dark) 0x55304478 else 0x557D91C9
        canvas.drawOval(cx - dp(100f), cy + dp(35f), cx + dp(104f), cy + dp(68f), paint)
        paint.shader = android.graphics.LinearGradient(
            cx - dp(90f), cy + dp(38f), cx + dp(90f), cy + dp(68f),
            if (dark) intArrayOf(0xFF168DB5.toInt(), 0xFF6241B9.toInt())
            else intArrayOf(0xFF8CCBFF.toInt(), 0xFFB6A5F4.toInt()),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawOval(cx - dp(91f), cy + dp(30f), cx + dp(91f), cy + dp(58f), paint)
        paint.shader = null

        // Focus portal, colored with the shared teal-to-violet identity.
        val arch = Path().apply {
            moveTo(cx - dp(48f), cy + dp(38f))
            lineTo(cx - dp(48f), cy - dp(5f))
            cubicTo(cx - dp(48f), cy - dp(74f), cx + dp(48f), cy - dp(74f), cx + dp(48f), cy - dp(5f))
            lineTo(cx + dp(48f), cy + dp(38f))
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(14f)
        paint.strokeCap = Paint.Cap.ROUND
        paint.shader = android.graphics.LinearGradient(
            cx - dp(60f), cy - dp(62f), cx + dp(60f), cy + dp(50f),
            intArrayOf(
                FocusPalette.heroPurple(dark),
                teal,
                if (dark) 0xFFB7E8D9.toInt() else 0xFF64B4A5.toInt()
            ),
            null, Shader.TileMode.CLAMP
        )
        paint.setShadowLayer(dp(7f), 0f, dp(3f), if (dark) 0x6655CFC1 else 0x4474AFA3)
        canvas.drawPath(arch, paint)
        paint.clearShadowLayer()
        paint.shader = null
        paint.strokeWidth = dp(3f)
        paint.color = if (dark) 0x66FFFFFF else 0x99FFFFFF.toInt()
        canvas.drawPath(arch, paint)
        paint.style = Paint.Style.FILL

        // Orbital details are intentionally fine and static.
        canvas.save()
        canvas.rotate(-18f, cx, cy)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1.6f)
        paint.color = if (dark) 0x667AD9FF else 0x8871AFA6.toInt()
        canvas.drawOval(cx - dp(91f), cy - dp(40f), cx + dp(91f), cy + dp(40f), paint)
        paint.strokeWidth = dp(1f)
        paint.color = if (dark) 0x44FFFFFF else 0x667B8F86
        canvas.drawOval(cx - dp(108f), cy - dp(29f), cx + dp(108f), cy + dp(29f), paint)
        canvas.restore()
        paint.style = Paint.Style.FILL

        // Calm mint energy sphere.
        paint.shader = RadialGradient(
            cx - dp(9f), cy - dp(18f), dp(39f),
            if (dark) intArrayOf(0xFFE8FFFF.toInt(), 0xFF83E5FF.toInt(), teal, 0xFF245E8D.toInt())
            else intArrayOf(0xFFFFFFFF.toInt(), 0xFFCBEBFF.toInt(), 0xFF72BFFF.toInt(), 0xFF3B8D84.toInt()),
            floatArrayOf(0f, .28f, .7f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy - dp(2f), dp(34f), paint)
        paint.shader = null

        // A small coral glass diamond balances the cool palette.
        val diamond = Path().apply {
            moveTo(cx - dp(78f), cy - dp(48f))
            lineTo(cx - dp(64f), cy - dp(66f))
            lineTo(cx - dp(49f), cy - dp(48f))
            lineTo(cx - dp(64f), cy - dp(30f))
            close()
        }
        paint.shader = android.graphics.LinearGradient(
            cx - dp(80f), cy - dp(65f), cx - dp(48f), cy - dp(30f),
            intArrayOf(0xFFE8D9FF.toInt(), purple),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawPath(diamond, paint)
        paint.shader = null

        paint.shader = RadialGradient(
            cx + dp(82f), cy - dp(47f), dp(17f),
            intArrayOf(0xFFFFFFFF.toInt(), 0xFFB6E7DB.toInt(), teal),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx + dp(82f), cy - dp(47f), dp(15f), paint)
        paint.shader = null

        paint.color = purple
        canvas.drawCircle(cx + dp(111f), cy + dp(3f), dp(3f), paint)
        canvas.drawCircle(cx - dp(107f), cy - dp(17f), dp(2.5f), paint)
        paint.color = if (dark) 0xCCFFFFFF.toInt() else 0xCCFFFFFF.toInt()
        canvas.drawCircle(cx - dp(91f), cy + dp(11f), dp(2f), paint)
        canvas.drawCircle(cx + dp(39f), cy - dp(76f), dp(2f), paint)

        canvas.restore()
        canvas.restoreToCount(save)
    }
}
