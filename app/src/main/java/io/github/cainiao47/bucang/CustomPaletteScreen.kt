package io.github.cainiao47.bucang

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
internal fun CustomPaletteScreen(initial: PaletteSeed, back: () -> Unit, apply: (PaletteSeed) -> Unit) {
    var hue by rememberSaveable { mutableIntStateOf(initial.hue) }
    var saturation by rememberSaveable { mutableIntStateOf(initial.saturation) }
    var lightness by rememberSaveable { mutableIntStateOf(initial.lightness) }
    var darkPreview by rememberSaveable { mutableStateOf(false) }
    val seed = remember(hue, saturation, lightness) { PaletteSeed(hue, saturation, lightness) }
    val scheme = remember(seed, darkPreview) { catalogColors(CatalogTheme.Custom, darkPreview, seed) }
    val hueStrip = remember {
        Brush.horizontalGradient((0..6).map { Color(PaletteSeed(it * 60 % 360, 88, 59).color()) })
    }
    BackHandler(onBack = back)
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = { CatalogTopBar("自定义配色", back) },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center) {
                    CatalogPrimaryButton(onClick = { apply(seed) }, modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                        Text("保存并应用")
                    }
                }
            }
        }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !darkPreview, onClick = { darkPreview = false }, label = { Text("浅色预览") })
                    FilterChip(selected = darkPreview, onClick = { darkPreview = true }, label = { Text("深色预览") })
                }
                PalettePreview(scheme)
                CatalogPanel(Modifier.fillMaxWidth(), shape = catalogShape) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(Modifier.size(24.dp), shape = RoundedCornerShape(7.dp), color = Color(seed.color()),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) { }
                            Text("基础颜色", style = MaterialTheme.typography.titleSmall)
                        }
                        Spacer(Modifier.height(14.dp))
                        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(8.dp)).background(hueStrip))
                        Spacer(Modifier.height(6.dp))
                        PaletteSlider("色相", hue, 359, "°") { hue = it }
                        PaletteSlider("饱和度", saturation, 100, "%") { saturation = it }
                        PaletteSlider("明度", lightness, 100, "%") { lightness = it }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaletteSlider(label: String, value: Int, maximum: Int, suffix: String, change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label)
        Text("$value$suffix", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Slider(value = value.toFloat(), onValueChange = { change(it.roundToInt()) },
        valueRange = 0f..maximum.toFloat(), modifier = Modifier.semantics { contentDescription = label })
}

@Composable
private fun PalettePreview(scheme: ColorScheme) {
    MaterialTheme(colorScheme = scheme) {
        Surface(color = scheme.background, contentColor = scheme.onBackground,
            shape = catalogShape, border = BorderStroke(1.dp, scheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CatalogTitle()
                Surface(color = scheme.background, contentColor = scheme.onBackground, shape = catalogShape) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("布料卡片", style = MaterialTheme.typography.titleSmall)
                            Text("库存 · 3 米", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        Surface(color = scheme.catalogPanelColor, contentColor = scheme.onBackground,
                            shape = catalogShape, modifier = if (LocalCatalogDesign.current == CatalogDesign.Soft)
                                Modifier.softContour(catalogShape) else Modifier) {
                            Text("用布", Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                Surface(color = scheme.primaryContainer, contentColor = scheme.onPrimaryContainer, shape = catalogShape) {
                    Text("强调色", Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
