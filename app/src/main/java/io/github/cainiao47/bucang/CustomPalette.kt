package io.github.cainiao47.bucang

import kotlin.math.pow
import kotlin.math.roundToInt

internal data class PaletteSeed(val hue: Int = 42, val saturation: Int = 78, val lightness: Int = 55) {
    fun color(): Long = hsl(hue, saturation / 100.0, lightness / 100.0)
}

internal fun customCatalogPalette(seed: PaletteSeed, dark: Boolean): CatalogPalette {
    val saturation = seed.saturation / 100.0
    val tone = seed.lightness / 100.0
    fun tint(chroma: Double, lightness: Double) = hsl(seed.hue, saturation * chroma, lightness)

    val highest = if (dark) tint(0.20, 0.25) else tint(0.25, 0.88)
    val onAccent = if (dark) tint(0.40, 0.10) else 0xFFFFFFFF
    var accentTone = if (dark) 0.68 + 0.20 * tone else 0.22 + 0.23 * tone
    var accent = tint(1.0, accentTone)
    // Keep saturated yellows and greens readable on the lightest or darkest catalog surface.
    while (contrast(accent, highest) < 4.5 || contrast(accent, onAccent) < 4.5) {
        val next = (accentTone + if (dark) 0.01 else -0.01).coerceIn(0.0, 1.0)
        if (next == accentTone) break
        accentTone = next
        accent = tint(1.0, accentTone)
    }
    return if (dark) CatalogPalette(
        accent = accent, onAccent = onAccent,
        wash = tint(0.50, 0.25), onWash = tint(0.40, 0.90),
        paper = tint(0.22, 0.095), panel = tint(0.22, 0.13),
        ink = tint(0.20, 0.94), mutedInk = tint(0.18, 0.77),
        low = tint(0.20, 0.11), raised = tint(0.22, 0.17),
        high = tint(0.23, 0.21), highest = highest,
        edge = tint(0.24, 0.38), strongEdge = tint(0.18, 0.67),
        inverse = tint(0.23, 0.91), onInverse = tint(0.25, 0.18),
    ) else CatalogPalette(
        accent = accent, onAccent = onAccent,
        wash = tint(0.58, 0.88), onWash = tint(0.50, 0.20),
        paper = tint(0.25, 0.95), panel = tint(0.25, 0.985),
        ink = tint(0.30, 0.14), mutedInk = tint(0.22, 0.31),
        low = tint(0.22, 0.97), raised = tint(0.26, 0.93),
        high = tint(0.27, 0.90), highest = highest,
        edge = tint(0.20, 0.77), strongEdge = tint(0.16, 0.47),
        inverse = tint(0.25, 0.22), onInverse = tint(0.23, 0.94),
    )
}

private fun hsl(hue: Int, saturation: Double, lightness: Double): Long {
    val amplitude = saturation * minOf(lightness, 1 - lightness)
    fun channel(offset: Int): Long {
        val position = (offset + hue / 30.0) % 12
        val component = lightness - amplitude * maxOf(-1.0, minOf(position - 3, 9 - position, 1.0))
        return (component * 255).roundToInt().coerceIn(0, 255).toLong()
    }
    return 0xFF000000L or (channel(0) shl 16) or (channel(8) shl 8) or channel(4)
}

private fun contrast(first: Long, second: Long): Double {
    fun luminance(color: Long): Double {
        fun linear(shift: Int): Double {
            val value = ((color shr shift) and 255) / 255.0
            return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linear(16) + 0.7152 * linear(8) + 0.0722 * linear(0)
    }
    val a = luminance(first)
    val b = luminance(second)
    return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
}
