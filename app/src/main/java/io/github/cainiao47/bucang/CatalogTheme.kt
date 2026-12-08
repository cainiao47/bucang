package io.github.cainiao47.bucang

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import org.json.JSONObject

internal data class CatalogPalette(
    val accent: Long, val onAccent: Long, val wash: Long, val onWash: Long,
    val paper: Long, val panel: Long, val ink: Long, val mutedInk: Long,
    val low: Long, val raised: Long, val high: Long, val highest: Long,
    val edge: Long, val strongEdge: Long, val inverse: Long, val onInverse: Long,
)

internal enum class CatalogTheme(val label: String) {
    Indigo("冷灰靛蓝"),
    Olive("暖灰橄榄绿"),
    Butter("奶油黄油"),
    Denim("雾蓝丹宁"),
    Terracotta("陶土赤褐"),
    Rose("烟粉豆沙"),
    Monochrome("柔灰黑白"),
    Custom("自定义");

    companion object {
        val presets = entries.filter { it != Custom }
        fun fromLabel(label: String) = entries.firstOrNull { it.label == label } ?: Indigo
    }
}

internal const val CUSTOM_PALETTE_KEY = "custom-palette"

internal fun JSONObject.customPalette(): PaletteSeed {
    val defaults = PaletteSeed()
    val custom = optJSONObject(CUSTOM_PALETTE_KEY) ?: return defaults
    return PaletteSeed(
        hue = custom.optInt("hue", defaults.hue).coerceIn(0, 359),
        saturation = custom.optInt("saturation", defaults.saturation).coerceIn(0, 100),
        lightness = custom.optInt("lightness", defaults.lightness).coerceIn(0, 100),
    )
}

internal fun PaletteSeed.toJson() = JSONObject()
    .put("hue", hue).put("saturation", saturation).put("lightness", lightness)

internal fun catalogColors(theme: CatalogTheme, dark: Boolean, seed: PaletteSeed = PaletteSeed()): ColorScheme {
    val palette = when {
        theme == CatalogTheme.Custom -> customCatalogPalette(seed, dark)
        theme == CatalogTheme.Monochrome && dark -> CatalogPalette(0xFFBABABA, 0xFF292929, 0xFF494949, 0xFFD8D8D8,
            0xFF252525, 0xFF2D2D2D, 0xFFCECECE, 0xFFBCBCBC,
            0xFF292929, 0xFF343434, 0xFF3C3C3C, 0xFF454545,
            0xFF575757, 0xFF969696, 0xFFCECECE, 0xFF363636)
        theme == CatalogTheme.Monochrome -> CatalogPalette(0xFF565656, 0xFFF4F4F4, 0xFFDBDBDB, 0xFF444444,
            0xFFF1F1F1, 0xFFF7F7F7, 0xFF454545, 0xFF595959,
            0xFFF4F4F4, 0xFFECECEC, 0xFFE5E5E5, 0xFFDEDEDE,
            0xFFC7C7C7, 0xFF7A7A7A, 0xFF474747, 0xFFEDEDED)
        theme == CatalogTheme.Butter && dark -> CatalogPalette(0xFFFFDA72, 0xFF493200, 0xFF61481A, 0xFFFFF1B9,
            0xFF211B12, 0xFF2B2217, 0xFFFBF0DB, 0xFFDBC7A6,
            0xFF261E15, 0xFF362918, 0xFF41331D, 0xFF4C3C24,
            0xFF735B36, 0xFFBBA37B, 0xFFF6E7C6, 0xFF3E2E15)
        theme == CatalogTheme.Butter -> CatalogPalette(0xFF8D5100, 0xFFFFFFFF, 0xFFFFE197, 0xFF543000,
            0xFFFFF1D5, 0xFFFFFAF0, 0xFF35250C, 0xFF634925,
            0xFFFFF6E2, 0xFFFFEBC4, 0xFFFFE5B5, 0xFFF8DA9E,
            0xFFD9BA81, 0xFF8C6D3F, 0xFF432D18, 0xFFFFF2D5)
        theme == CatalogTheme.Denim && dark -> CatalogPalette(0xFFABDDF8, 0xFF10364C, 0xFF274B64, 0xFFD6F1FF,
            0xFF141D28, 0xFF1B2634, 0xFFEBF6FE, 0xFFBDD3E6,
            0xFF17212D, 0xFF233140, 0xFF2B3C4D, 0xFF34485A,
            0xFF526D84, 0xFF9AB4CA, 0xFFDEEEF9, 0xFF223849)
        theme == CatalogTheme.Denim -> CatalogPalette(0xFF356181, 0xFFFFFFFF, 0xFFD4ECFC, 0xFF173A56,
            0xFFECF5FC, 0xFFFBFDFF, 0xFF1C3041, 0xFF405A71,
            0xFFF2F8FD, 0xFFE5F1FB, 0xFFDBEBF8, 0xFFD2E6F6,
            0xFFB6CDDF, 0xFF637F94, 0xFF283F54, 0xFFE9F5FD)
        theme == CatalogTheme.Terracotta && dark -> CatalogPalette(0xFFFFB2B7, 0xFF571F2C, 0xFF713640, 0xFFFFE0DF,
            0xFF27171B, 0xFF302024, 0xFFFDECF0, 0xFFDFBDC6,
            0xFF2B1B1F, 0xFF3A272C, 0xFF473137, 0xFF543B43,
            0xFF7D5663, 0xFFC099A7, 0xFFF5E1E7, 0xFF412A32)
        theme == CatalogTheme.Terracotta -> CatalogPalette(0xFFA0394C, 0xFFFFFFFF, 0xFFFFCCD1, 0xFF57202F,
            0xFFFFEDEE, 0xFFFFF9F9, 0xFF38232A, 0xFF684650,
            0xFFFFF3F3, 0xFFFFE3E7, 0xFFFBDADF, 0xFFF8CCD4,
            0xFFE2B6C0, 0xFF946779, 0xFF4A2A36, 0xFFFFEEF2)
        theme == CatalogTheme.Rose && dark -> CatalogPalette(0xFFF9C0DE, 0xFF501F3A, 0xFF63364F, 0xFFFFDEEF,
            0xFF241821, 0xFF2E202A, 0xFFFBEFF6, 0xFFE1BED1,
            0xFF281C25, 0xFF392A34, 0xFF45313E, 0xFF533A4A,
            0xFF785368, 0xFFBB96AA, 0xFFF3E1EC, 0xFF402A3A)
        theme == CatalogTheme.Rose -> CatalogPalette(0xFF884765, 0xFFFFFFFF, 0xFFF8DAEB, 0xFF54293F,
            0xFFFCEFF6, 0xFFFFFBFE, 0xFF392631, 0xFF684A5A,
            0xFFFEF5FA, 0xFFF8E6EF, 0xFFF2DEE9, 0xFFECD5E3,
            0xFFD6B8CB, 0xFF8E687F, 0xFF493344, 0xFFFCEEF7)
        theme == CatalogTheme.Indigo && dark -> CatalogPalette(0xFFD7BCFF, 0xFF37225B, 0xFF4F367E, 0xFFEFE0FF,
            0xFF1E1828, 0xFF271E34, 0xFFF5EDFF, 0xFFD5C4EA,
            0xFF221C2D, 0xFF302640, 0xFF3B2E4D, 0xFF47365A,
            0xFF6A5382, 0xFFB2A0C7, 0xFFEDE1FA, 0xFF382948)
        dark -> CatalogPalette(0xFFC8EAB6, 0xFF263C20, 0xFF3F5536, 0xFFE6F8DB,
            0xFF191F17, 0xFF21291E, 0xFFEEF6E9, 0xFFC7D7BF,
            0xFF1D231A, 0xFF2B3527, 0xFF344031, 0xFF3E4C39,
            0xFF57684F, 0xFFA0B496, 0xFFE6F0E0, 0xFF2D3929)
        theme == CatalogTheme.Indigo -> CatalogPalette(0xFF6441A0, 0xFFFFFFFF, 0xFFE8D9FF, 0xFF38225C,
            0xFFF6EEFD, 0xFFFFFAFF, 0xFF2F2240, 0xFF5B4B6E,
            0xFFF9F2FE, 0xFFF2E7FC, 0xFFEBE0F8, 0xFFE5D6F5,
            0xFFD2BDE8, 0xFF806B98, 0xFF423151, 0xFFF8ECFF)
        else -> CatalogPalette(0xFF4B6639, 0xFFFFFFFF, 0xFFE2F0D5, 0xFF2C4221,
            0xFFF0F6E9, 0xFFFCFEF8, 0xFF283225, 0xFF4E6145,
            0xFFF5F8EE, 0xFFE9F2E1, 0xFFE2EDD8, 0xFFDCE8D2,
            0xFFBFCFB5, 0xFF6C8261, 0xFF35432E, 0xFFF2F7ED)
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
