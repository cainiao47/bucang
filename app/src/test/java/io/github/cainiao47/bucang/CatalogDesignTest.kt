package io.github.cainiao47.bucang

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogDesignTest {
    @Test fun storedStyleIdsRoundTripAndOlderInstallsKeepThePreviewStyle() {
        val styles = CatalogDesign.entries
        assertEquals(styles.size, styles.map { it.id }.toSet().size)
        for (style in styles) assertEquals(style, CatalogDesign.fromId(style.id))
        assertEquals(CatalogDesign.Soft, CatalogDesign.fromId(null))
        assertEquals(CatalogDesign.Soft, CatalogDesign.fromId("original"))
        assertEquals(CatalogDesign.Soft, CatalogDesign.fromId("unknown"))
    }

    @Test fun warmSurfacesKeepReadableTextAcrossPresetsAndCustomSamples() {
        val seeds = listOf(PaletteSeed(), PaletteSeed(0, 100, 0), PaletteSeed(120, 100, 100), PaletteSeed(240, 100, 50))
        for (dark in listOf(false, true)) {
            val presets = CatalogTheme.presets.map { it.label to catalogColors(it, dark) }
            val custom = seeds.map { it.toString() to catalogColors(CatalogTheme.Custom, dark, it) }
            for ((name, palette) in presets + custom) {
                val colors = CatalogDesign.Warm.colors(palette)
                assertTrue("$name dark=$dark background text", contrast(colors.background, colors.onBackground) >= 4.5f)
                assertTrue("$name dark=$dark primary button", contrast(colors.primaryContainer, colors.onPrimaryContainer) >= 4.5f)
                assertTrue("$name dark=$dark selected row", contrast(colors.secondaryContainer, colors.onSecondaryContainer) >= 4.5f)
            }
        }
    }

    private fun contrast(first: Color, second: Color): Float {
        val a = first.luminance()
        val b = second.luminance()
        return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
    }
}
