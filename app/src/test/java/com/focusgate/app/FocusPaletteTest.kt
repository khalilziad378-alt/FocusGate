package com.focusgate.app

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class FocusPaletteTest {
    @Test
    fun textAndAccentColorsRemainReadableInBothThemes() {
        for (dark in listOf(false, true)) {
            val background = FocusPalette.background(dark)
            assertTrue(
                "Primary text must meet WCAG AA contrast in dark=$dark",
                contrastRatio(FocusPalette.primaryText(dark), background) >= 4.5
            )
            assertTrue(
                "Secondary text must meet WCAG AA contrast in dark=$dark",
                contrastRatio(FocusPalette.secondaryText(dark), background) >= 4.5
            )
            assertTrue(
                "Primary accent text must meet WCAG AA contrast on cards in dark=$dark",
                contrastRatio(FocusPalette.accentText(dark), FocusPalette.surface(dark)) >= 4.5
            )
            assertTrue(
                "Primary button text must meet WCAG AA contrast in dark=$dark",
                contrastRatio(FocusPalette.primaryButtonText(dark), FocusPalette.primaryButton(dark)) >= 4.5
            )
            assertTrue(
                "Primary button must remain distinguishable from cards in dark=$dark",
                contrastRatio(FocusPalette.primaryButton(dark), FocusPalette.surface(dark)) >= 3.0
            )
            assertTrue(
                "Success text must meet WCAG AA contrast on cards in dark=$dark",
                contrastRatio(FocusPalette.success(dark), FocusPalette.surface(dark)) >= 4.5
            )
            assertTrue(
                "Warning text must meet WCAG AA contrast on cards in dark=$dark",
                contrastRatio(FocusPalette.warning(dark), FocusPalette.surface(dark)) >= 4.5
            )
            assertTrue(
                "Danger text must meet WCAG AA contrast on cards in dark=$dark",
                contrastRatio(FocusPalette.danger(dark), FocusPalette.surface(dark)) >= 4.5
            )
            assertTrue(
                "Success tags must meet WCAG AA contrast on their tinted surface in dark=$dark",
                contrastRatio(FocusPalette.success(dark), FocusPalette.accentSurface(dark)) >= 4.5
            )
        }
    }

    @Test
    fun paletteUsesTheApprovedWarmNeutralAndTealSurfaces() {
        assertColor(FocusPalette.background(false), 0xFFF4F3EE.toInt())
        assertColor(FocusPalette.surface(false), 0xFFFFFFFF.toInt())
        assertColor(FocusPalette.elevatedSurface(false), 0xFFF8F8F4.toInt())
        assertColor(FocusPalette.accent(false), 0xFF238F86.toInt())
        assertColor(FocusPalette.secondaryText(false), 0xFF63706A.toInt())
        assertColor(FocusPalette.warning(false), 0xFFA56628.toInt())
        assertColor(FocusPalette.background(true), 0xFF0B151C.toInt())
        assertColor(FocusPalette.surface(true), 0xFF14232D.toInt())
        assertColor(FocusPalette.elevatedSurface(true), 0xFF1A2D39.toInt())
        assertColor(FocusPalette.accent(true), 0xFF55CFC1.toInt())
    }

    private fun assertColor(actual: Int, expected: Int) {
        org.junit.Assert.assertEquals(expected, actual)
    }

    private fun contrastRatio(foreground: Int, background: Int): Double {
        val first = luminance(foreground)
        val second = luminance(background)
        return (max(first, second) + 0.05) / (min(first, second) + 0.05)
    }

    private fun luminance(color: Int): Double {
        fun linear(channel: Int): Double {
            val value = channel / 255.0
            return if (value <= 0.04045) value / 12.92
            else ((value + 0.055) / 1.055).pow(2.4)
        }

        val red = linear((color shr 16) and 0xFF)
        val green = linear((color shr 8) and 0xFF)
        val blue = linear(color and 0xFF)
        return 0.2126 * red + 0.7152 * green + 0.0722 * blue
    }
}
