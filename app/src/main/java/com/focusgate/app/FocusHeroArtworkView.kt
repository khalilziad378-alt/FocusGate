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
 * Lightweight vector artwork for FocusGate. All shapes are drawn with Canvas:
 * no bitmap packs, 3D engine, network images, or extra runtime dependencies.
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
        val save = canvas.save()
        val radius = dp(24f)
        rect.set(0f, 0f, w, h)
        paint.shader = android.graphics.LinearGradient(
            0f, 0f, w, h,
            if (dark) intArrayOf(0xFF392C72.toInt(), 0xFF1E4960.toInt(), 0xFF152B43.toInt())
            else intArrayOf(0xFFE7E2FF.toInt(), 0xFFE4F5F1.toInt(), 0xFFDDEAFB.toInt()),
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
            if (dark) intArrayOf(0x886F65FF.toInt(), 0x332BC7C1, 0x00151B3A)
            else intArrayOf(0x887B70EE.toInt(), 0x3341BBA8, 0x00FFFFFF),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, glowRadius, paint)
        paint.shader = null

        // Floating perspective platform.
        paint.color = if (dark) 0x55202A52 else 0x556A72B2
        canvas.drawOval(cx - dp(100f), cy + dp(35f), cx + dp(104f), cy + dp(68f), paint)
        paint.shader = android.graphics.LinearGradient(
            cx - dp(90f), cy + dp(38f), cx + dp(90f), cy + dp(68f),
            if (dark) intArrayOf(0xFF4A4E9D.toInt(), 0xFF263C66.toInt())
            else intArrayOf(0xFF9A91E8.toInt(), 0xFF65B9B0.toInt()),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawOval(cx - dp(91f), cy + dp(30f), cx + dp(91f), cy + dp(58f), paint)
        paint.shader = null

        // The portal arch is a layered, dimensional outline.
        val arch = Path().apply {
            moveTo(cx - dp(48f), cy + dp(38f))
            lineTo(cx - dp(48f), cy - dp(5f))
            cubicTo(cx - dp(48f), cy - dp(74f), cx + dp(48f), cy - dp(74f), cx + dp(48f), cy - dp(5f))
            lineTo(cx + dp(48f), cy + dp(38f))
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(15f)
        paint.strokeCap = Paint.Cap.ROUND
        paint.shader = android.graphics.LinearGradient(
            cx - dp(60f), cy - dp(62f), cx + dp(60f), cy + dp(50f),
            if (dark) intArrayOf(0xFFD6CFFF.toInt(), 0xFF8B83FF.toInt(), 0xFF4ED8D0.toInt())
            else intArrayOf(0xFF7567E8.toInt(), 0xFF897AF3.toInt(), 0xFF22A99E.toInt()),
            null, Shader.TileMode.CLAMP
        )
        paint.setShadowLayer(dp(12f), 0f, dp(5f), if (dark) 0xAA8B83FF.toInt() else 0x66756BE8)
        canvas.drawPath(arch, paint)
        paint.clearShadowLayer()
        paint.shader = null
        paint.strokeWidth = dp(4f)
        paint.color = if (dark) 0x88FFFFFF.toInt() else 0x99FFFFFF.toInt()
        canvas.drawPath(arch, paint)
        paint.style = Paint.Style.FILL

        // Orbit rings add a restrained 3D / motion cue.
        canvas.save()
        canvas.rotate(-18f, cx, cy)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2f)
        paint.color = if (dark) 0x887FE5DF.toInt() else 0x886A76CF.toInt()
        canvas.drawOval(cx - dp(91f), cy - dp(40f), cx + dp(91f), cy + dp(40f), paint)
        paint.strokeWidth = dp(1f)
        paint.color = if (dark) 0x55FFFFFF else 0x66706DB2
        canvas.drawOval(cx - dp(108f), cy - dp(29f), cx + dp(108f), cy + dp(29f), paint)
        canvas.restore()
        paint.style = Paint.Style.FILL

        // Glowing energy sphere.
        paint.shader = RadialGradient(
            cx - dp(9f), cy - dp(18f), dp(39f),
            if (dark) intArrayOf(0xFFFFFFFF.toInt(), 0xFFBFB8FF.toInt(), 0xFF6259D9.toInt(), 0xFF322C77.toInt())
            else intArrayOf(0xFFFFFFFF.toInt(), 0xFFD8D3FF.toInt(), 0xFF8B7FEA.toInt(), 0xFF5B55BD.toInt()),
            floatArrayOf(0f, .28f, .7f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy - dp(2f), dp(34f), paint)
        paint.shader = null

        // Small floating glass-like geometry.
        val diamond = Path().apply {
            moveTo(cx - dp(78f), cy - dp(48f))
            lineTo(cx - dp(64f), cy - dp(66f))
            lineTo(cx - dp(49f), cy - dp(48f))
            lineTo(cx - dp(64f), cy - dp(30f))
            close()
        }
        paint.shader = android.graphics.LinearGradient(
            cx - dp(80f), cy - dp(65f), cx - dp(48f), cy - dp(30f),
            intArrayOf(0xFFE9E4FF.toInt(), 0xFF8F83F2.toInt()),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawPath(diamond, paint)
        paint.shader = null

        paint.shader = RadialGradient(
            cx + dp(82f), cy - dp(47f), dp(17f),
            intArrayOf(0xFFFFFFFF.toInt(), 0xFF8DE5DD.toInt(), 0xFF379F9E.toInt()),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx + dp(82f), cy - dp(47f), dp(15f), paint)
        paint.shader = null

        paint.color = if (dark) 0xFFFFE3A4.toInt() else 0xFF6A5BD5.toInt()
        canvas.drawCircle(cx + dp(111f), cy + dp(3f), dp(3f), paint)
        canvas.drawCircle(cx - dp(107f), cy - dp(17f), dp(2.5f), paint)
        paint.color = 0xCCFFFFFF.toInt()
        canvas.drawCircle(cx - dp(91f), cy + dp(11f), dp(2f), paint)
        canvas.drawCircle(cx + dp(39f), cy - dp(76f), dp(2f), paint)

        canvas.restore()
        canvas.restoreToCount(save)
    }
}
