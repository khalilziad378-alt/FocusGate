package com.focusgate.app

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.widget.Button
import android.widget.LinearLayout

/**
 * Small shared native-view styling primitives.
 * Keeps secondary screens visually aligned and gives buttons a comfortable touch target.
 */
internal object FocusUiComponents {
    fun card(
        context: Context,
        dark: Boolean,
        horizontalPaddingDp: Int = 15,
        verticalPaddingDp: Int = 14,
        cornerRadiusDp: Int = 18,
        bottomMarginDp: Int = 12,
        elevationDp: Int = 2
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(context, horizontalPaddingDp), dp(context, verticalPaddingDp),
            dp(context, horizontalPaddingDp), dp(context, verticalPaddingDp))
        background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            FocusPalette.cardGradient(dark)
        ).apply {
            cornerRadius = dp(context, cornerRadiusDp).toFloat()
            setStroke(dp(context, 1), FocusPalette.border(dark))
        }
        elevation = dp(context, elevationDp).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(context, bottomMarginDp)
        }
    }

    fun styleButton(
        context: Context,
        button: Button,
        dark: Boolean,
        primary: Boolean,
        horizontalPaddingDp: Int = 12,
        verticalPaddingDp: Int = 6,
        cornerRadiusDp: Int = 15
    ) {
        button.apply {
            isAllCaps = false
            setTextColor(if (primary) 0xFFFFFFFF.toInt() else FocusPalette.accent(dark))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                if (primary) FocusPalette.primaryButtonGradient(dark)
                else FocusPalette.secondaryButtonGradient(dark)
            ).apply {
                cornerRadius = dp(context, cornerRadiusDp).toFloat()
                setStroke(dp(context, 1), if (primary) FocusPalette.primaryButton(dark) else FocusPalette.border(dark))
            }
            stateListAnimator = null
            minimumHeight = maxOf(minimumHeight, dp(context, 48))
            setPadding(dp(context, horizontalPaddingDp), dp(context, verticalPaddingDp),
                dp(context, horizontalPaddingDp), dp(context, verticalPaddingDp))
        }
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
