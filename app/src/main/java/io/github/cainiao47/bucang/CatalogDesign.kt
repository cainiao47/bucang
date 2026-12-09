package io.github.cainiao47.bucang

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

internal enum class CatalogDesign(
    val id: String, val label: String, val description: String,
    val controlRadius: Int, cardRadius: Int, panelRadius: Int,
) {
    Warm("warm", "WM极简", "平整的版面、柔和的色块和轻透的筛选面板", 16, 15, 24),
    Soft("soft", "拟物", "同色浅凹输入框与轻凸按钮、条目和面板", 14, 17, 22);

    val controlShape = RoundedCornerShape(controlRadius.dp)
    val cardShape = RoundedCornerShape(cardRadius.dp)
    val panelShape = RoundedCornerShape(panelRadius.dp)
    val sheetShape = RoundedCornerShape(topStart = panelRadius.dp, topEnd = panelRadius.dp)
    val shapes = Shapes(extraSmall = controlShape, small = controlShape, medium = cardShape,
        large = panelShape, extraLarge = panelShape)

    fun colors(scheme: ColorScheme): ColorScheme = if (this == Warm) scheme.copy(
        background = lerp(scheme.background, scheme.surface, 0.42f),
        primaryContainer = lerp(scheme.primaryContainer, scheme.surface, 0.26f),
        secondaryContainer = lerp(scheme.secondaryContainer, scheme.surface, 0.20f),
    ) else scheme

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: Soft
    }
}

internal val LocalCatalogDesign = staticCompositionLocalOf { CatalogDesign.Soft }
internal val catalogShape @Composable get() = LocalCatalogDesign.current.controlShape
internal val catalogCardShape @Composable get() = LocalCatalogDesign.current.cardShape
internal val catalogPanelShape @Composable get() = LocalCatalogDesign.current.panelShape
internal val catalogSheetShape @Composable get() = LocalCatalogDesign.current.sheetShape
