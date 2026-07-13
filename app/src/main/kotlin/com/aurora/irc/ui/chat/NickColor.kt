package com.aurora.irc.ui.chat

import androidx.compose.ui.graphics.Color
import kotlin.math.abs

/**
 * Deterministic per-nick color: the same nick always maps to the same hue, so
 * users become recognisable at a glance without a config step.
 *
 * Saturation/lightness are tuned per theme so text stays legible on either
 * background. Pure function — safe to call inline while rendering.
 */
fun nickColor(nick: String, darkTheme: Boolean): Color {
    val hue = (abs(nick.lowercase().hashCode()) % 360).toFloat()
    val saturation = if (darkTheme) 0.55f else 0.65f
    val lightness = if (darkTheme) 0.70f else 0.42f
    return hslToColor(hue, saturation, lightness)
}

private fun hslToColor(h: Float, s: Float, l: Float): Color {
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r, g, b) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(r + m, g + m, b + m)
}
