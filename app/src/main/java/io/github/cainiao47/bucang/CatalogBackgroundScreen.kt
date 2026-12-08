package io.github.cainiao47.bucang

import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val liveBlur = Build.VERSION.SDK_INT >= 31

@Composable
internal fun CatalogBackgroundLayer(store: CatalogBackgroundStore, options: CatalogBackgroundOptions,
                                    modifier: Modifier = Modifier, draftBlur: Int = options.blur) {
    if (!options.enabled || !options.hasImage || options.opacity == 0) return
    val base by key(options.revision) { produceState<Bitmap?>(null, store) { value = store.load() } }
    val source = base ?: return
    val softwareRadius = if (liveBlur) 0 else options.blur
    val rendered by key(source) {
        produceState(source, softwareRadius) {
            value = withContext(Dispatchers.Default) { blurBackground(source, softwareRadius) }
        }
    }
    val picture = remember(rendered) { rendered.asImageBitmap() }
    val background = MaterialTheme.colorScheme.background
    Box(modifier) {
        Image(picture, contentDescription = null, contentScale = ContentScale.Crop,
            alignment = BiasAlignment(horizontalBias = 0f, verticalBias = options.vertical / 50f - 1f),
            modifier = Modifier.matchParentSize().alpha(options.opacity / 100f)
                .blur(if (liveBlur) draftBlur.dp else 0.dp))
        Box(Modifier.matchParentSize().drawWithCache {
            val topLength = minOf(152.dp.toPx(), size.height * 0.48f)
            val bottomLength = minOf(52.dp.toPx(), size.height * 0.16f)
            val clear = background.copy(alpha = 0f)
            val top = Brush.verticalGradient(
                0f to background, 0.21f to background.copy(alpha = 0.92f),
                0.56f to background.copy(alpha = 0.48f), 0.83f to background.copy(alpha = 0.12f),
                1f to clear, endY = topLength)
            val bottom = Brush.verticalGradient(
                0f to clear, 0.57f to background.copy(alpha = 0.38f), 1f to background,
                startY = size.height - bottomLength, endY = size.height)
            onDrawBehind {
                if (size.height > 0f) {
                    drawRect(top)
                    drawRect(bottom)
                }
            }
        })
    }
}

@Composable
internal fun CatalogBackgroundScreen(store: CatalogBackgroundStore, back: () -> Unit) {
    val options by store.options.collectAsState()
    val scope = rememberCoroutineScope()
    var opacity by remember(options.opacity) { mutableFloatStateOf(options.opacity.toFloat()) }
    var blur by remember(options.blur) { mutableFloatStateOf(options.blur.toFloat()) }
    var vertical by remember(options.vertical) { mutableFloatStateOf(options.vertical.toFloat()) }
    var busy by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }

    fun runChange(failureMessage: String, change: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try { change() }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { message = failureMessage }
            finally { busy = false }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runChange("图片导入失败。请选择小于 32 MB 的有效图片。") { store.choose(uri) }
    }
    BackHandler { if (!busy) back() }
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = { CatalogTopBar("自定义背景", back, backEnabled = !busy) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("首页预览", style = MaterialTheme.typography.titleMedium)
                Surface(shape = catalogShape, border = androidx.compose.foundation.BorderStroke(1.dp,
                    MaterialTheme.colorScheme.outlineVariant), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxWidth()) {
                        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Text("筛选", Modifier.fillMaxWidth().padding(12.dp),
                                style = MaterialTheme.typography.labelLarge)
                        }
                        Box(Modifier.fillMaxWidth().height(266.dp), contentAlignment = Alignment.Center) {
                            CatalogBackgroundLayer(store, options.copy(opacity = opacity.roundToInt(), vertical = vertical.roundToInt()),
                                Modifier.matchParentSize(), blur.roundToInt())
                            if (options.hasImage && options.enabled) {
                                CatalogBackgroundSample(Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp, vertical = 4.dp))
                            } else {
                                Text(if (options.hasImage) "背景已关闭" else "未选择背景",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                Button(onClick = { picker.launch(arrayOf("image/*")) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(if (options.hasImage) "更换图片" else "选择图片")
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (options.hasImage) {
                    OutlinedCard(Modifier.fillMaxWidth(), shape = catalogShape) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("在首页显示背景", Modifier.weight(1f))
                                Switch(checked = options.enabled, enabled = !busy, onCheckedChange = store::setEnabled)
                            }
                            Text("图片透明度 ${100 - opacity.roundToInt()}%")
                            Slider(value = 100f - opacity, onValueChange = { opacity = 100f - it },
                                onValueChangeFinished = { store.setOpacity(opacity.roundToInt()) },
                                modifier = Modifier.semantics { contentDescription = "图片透明度" },
                                valueRange = 0f..100f, enabled = !busy && options.enabled)
                            Text("模糊度 ${(blur * 100 / 36).roundToInt()}%")
                            Slider(value = blur, onValueChange = { blur = it },
                                onValueChangeFinished = { store.setBlur(blur.roundToInt()) },
                                modifier = Modifier.semantics { contentDescription = "模糊度" },
                                valueRange = 0f..36f, enabled = !busy && options.enabled)
                            Text("上下取景 ${vertical.roundToInt()}%")
                            Slider(value = vertical, onValueChange = { vertical = it },
                                onValueChangeFinished = { store.setVertical(vertical.roundToInt()) },
                                modifier = Modifier.semantics { contentDescription = "背景上下取景" },
                                valueRange = 0f..100f, enabled = !busy && options.enabled)
                        }
                    }
                    OutlinedButton(onClick = { confirmRemove = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text("移除背景图片")
                    }
                }
            }
        }
    }
    if (confirmRemove) AlertDialog(onDismissRequest = { confirmRemove = false },
        title = { Text("移除背景图片？") },
        text = { Text("首页将恢复为主题底色。") },
        confirmButton = {
            TextButton(onClick = {
                confirmRemove = false
                runChange("背景图片移除失败，请重试。") { store.clear() }
            }) { Text("移除") }
        },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("取消") } })
}

@Composable
private fun CatalogBackgroundSample(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth(), shape = catalogShape, color = colors.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant)) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(Modifier.size(52.dp), shape = catalogShape, color = colors.surfaceContainerHigh) {
                Box(contentAlignment = Alignment.Center) {
                    CatalogIcon(R.drawable.ic_photo, modifier = Modifier.size(22.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                Text("示例布料", style = MaterialTheme.typography.titleSmall)
                Text("库存 · 3 米", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            CatalogIcon(R.drawable.ic_scissors, modifier = Modifier.size(20.dp))
        }
    }
}
