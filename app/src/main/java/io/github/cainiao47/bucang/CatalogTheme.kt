package io.github.cainiao47.bucang

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

private data class CatalogPalette(
    val accent: Long, val onAccent: Long, val wash: Long, val onWash: Long,
    val paper: Long, val panel: Long, val ink: Long, val mutedInk: Long,
    val low: Long, val raised: Long, val high: Long, val highest: Long,
    val edge: Long, val strongEdge: Long, val inverse: Long, val onInverse: Long,
)

internal fun catalogColors(cool: Boolean, dark: Boolean): ColorScheme {
    val palette = when {
        cool && dark -> CatalogPalette(0xFFCDC1FF, 0xFF302250, 0xFF42365D, 0xFFE8DFFF,
            0xFF191821, 0xFF201E2A, 0xFFF2EDF9, 0xFFC8C0D5,
            0xFF1C1A25, 0xFF282534, 0xFF302D3F, 0xFF393547,
            0xFF5A536A, 0xFFAAA0B8, 0xFFE9E2F2, 0xFF30283E)
        dark -> CatalogPalette(0xFFD3DB98, 0xFF30380D, 0xFF3C4626, 0xFFE1EAC2,
            0xFF191B13, 0xFF212419, 0xFFEEF0E1, 0xFFC4C9AE,
            0xFF1C1E15, 0xFF2A2E20, 0xFF333827, 0xFF3B402E,
            0xFF535A42, 0xFFA5AD8B, 0xFFE5E9D4, 0xFF2D3320)
        cool -> CatalogPalette(0xFF5B487C, 0xFFFFFFFF, 0xFFDFD4F0, 0xFF302545,
            0xFFF5F1F3, 0xFFFDFBFA, 0xFF20243A, 0xFF505168,
            0xFFF9F5F7, 0xFFF0EAF3, 0xFFEAE3EF, 0xFFE1D8E8,
            0xFFC8BFD2, 0xFF79738B, 0xFF322C40, 0xFFF5EDF9)
        else -> CatalogPalette(0xFF4C5B24, 0xFFFFFFFF, 0xFFDDE8BF, 0xFF293618,
            0xFFF2F0E5, 0xFFFEFCF4, 0xFF23291C, 0xFF505842,
            0xFFF9F7EE, 0xFFEDEDDC, 0xFFE6E8D4, 0xFFDFE3CB,
            0xFFC2C7AA, 0xFF737C5E, 0xFF313A27, 0xFFF1F2E3)
    }
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return with(palette) { base.copy(
        primary = Color(accent), onPrimary = Color(onAccent), primaryContainer = Color(wash), onPrimaryContainer = Color(onWash),
        secondary = Color(accent), onSecondary = Color(onAccent), secondaryContainer = Color(wash), onSecondaryContainer = Color(onWash),
        tertiary = Color(accent), onTertiary = Color(onAccent), tertiaryContainer = Color(wash), onTertiaryContainer = Color(onWash),
        background = Color(paper), onBackground = Color(ink), surface = Color(panel), onSurface = Color(ink),
        surfaceVariant = Color(high), onSurfaceVariant = Color(mutedInk), surfaceTint = Color(accent),
        surfaceDim = Color(paper), surfaceBright = Color(panel), surfaceContainerLowest = Color(panel),
        surfaceContainerLow = Color(low), surfaceContainer = Color(raised), surfaceContainerHigh = Color(high),
        surfaceContainerHighest = Color(highest),
        outline = Color(strongEdge), outlineVariant = Color(edge), inverseSurface = Color(inverse),
        inverseOnSurface = Color(onInverse), inversePrimary = Color(if (dark) onAccent else wash),
    ) }
}
