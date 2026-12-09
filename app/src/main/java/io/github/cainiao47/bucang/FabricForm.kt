package io.github.cainiao47.bucang

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.json.JSONArray

internal fun JSONObject.values(key: String): List<String> {
    val items = optJSONArray(key) ?: return emptyList()
    return (0 until items.length()).map { items.optString(it) }.filter(String::isNotBlank).distinct()
}

internal const val CUSTOM_CATEGORY_KEY = "custom-categories"
internal fun validCategory(value: String): Boolean =
    value.isNotBlank() && value.length <= 60 && value == value.trim() && value != "全部" && value.none(Char::isISOControl)

internal fun JSONObject.categories() =
    (fabricTypes.keys + values(CUSTOM_CATEGORY_KEY).filter(::validCategory)).distinct()

internal fun typePreference(origin: String, category: String) = "types-v5-$origin-$category"

internal fun JSONObject.types(origin: String, category: String): List<String> =
    typePreference(origin, category).let { if (has(it)) values(it) else fabricTypes[category].orEmpty() }

internal fun JSONObject.defaultMeasure(): String =
    optString("default-unit", Measure.METRE.name).takeIf { unit -> Measure.entries.any { it.name == unit } }
        ?: Measure.METRE.name

@Composable
internal fun FabricForm(model: InventoryModel, prefs: JSONObject, item: Fabric?,
                        occupiedLocations: List<String>, template: Fabric? = null, close: () -> Unit) {
    val source = item ?: template
    var name by rememberSaveable { mutableStateOf(source?.name.orEmpty()) }
    var origin by rememberSaveable { mutableStateOf(source?.origin ?: "国产") }
    var category by rememberSaveable { mutableStateOf(source?.category ?: "布料") }
    var addingGroup by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var categoryName by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf(source?.type.orEmpty()) }
    var location by rememberSaveable { mutableStateOf(source?.location.orEmpty()) }
    var aliases by rememberSaveable { mutableStateOf(source?.aliases.orEmpty()) }
    var dimensions by rememberSaveable { mutableStateOf(source?.dimensions.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(source?.notes.orEmpty()) }
    var unit by rememberSaveable { mutableStateOf(source?.unit ?: prefs.defaultMeasure()) }
    var ids by rememberSaveable { mutableStateOf(source?.photos.orEmpty()) }
    var threshold by rememberSaveable {
        mutableStateOf(source?.let { fabric -> fabric.lowStockAt?.let(fabric.measure::format) }.orEmpty())
    }
    var quantity by rememberSaveable { mutableStateOf("") }
    var cm by rememberSaveable { mutableStateOf(false) }
    var enterAreaDirectly by rememberSaveable { mutableStateOf(false) }
    var areaCm by rememberSaveable { mutableStateOf(true) }
    var length by rememberSaveable { mutableStateOf(source?.lengthMm?.let(::formatCm).orEmpty()) }
    var width by rememberSaveable { mutableStateOf(source?.widthMm?.let(::formatCm).orEmpty()) }
    var areaLength by rememberSaveable { mutableStateOf(length) }
    var areaWidth by rememberSaveable { mutableStateOf(width) }
    var tags by rememberSaveable { mutableStateOf(source?.tags.orEmpty()) }
    var showExtras by rememberSaveable { mutableStateOf(item != null) }
    var pendingCamera by rememberSaveable { mutableStateOf<String?>(null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var imported by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photoIds = ids.split(',').filter(String::isNotEmpty)
    val measure = Measure.valueOf(unit)
    val areaInput = item == null && measure == Measure.AREA
    val useDimensions = areaInput && !enterAreaDirectly
    val entered = if (useDimensions) areaOfDimensions(areaLength, areaWidth, areaCm) else measure.parse(quantity, cm)
    val unknown = if (useDimensions) areaLength.isBlank() && areaWidth.isBlank() else quantity.isBlank()
    val lowStockAt = measure.parse(threshold)?.takeIf { it > 0 }
    val thresholdValid = threshold.isBlank() || lowStockAt != null
    val widthMm = if (useDimensions) dimensionMm(areaWidth, areaCm) else centimetres(width)
    val lengthMm = when {
        measure.isLength -> null
        useDimensions -> dimensionMm(areaLength, areaCm)
        else -> centimetres(length)
    }
    val sizeValid = useDimensions || ((width.isBlank() || widthMm != null) &&
        (measure.isLength || length.isBlank() || lengthMm != null) &&
        (measure != Measure.AREA || validRectangle(lengthMm, widthMm, if (item != null) item.remaining else entered)))

    fun import(uris: List<Uri>, after: () -> Unit = {}) {
        val candidates = uris.take((12 - photoIds.size).coerceAtLeast(0))
        if (candidates.isEmpty()) { after(); return }
        busy = true
        scope.launch {
            try {
                for (uri in candidates) {
                    try {
                        val id = model.importPhoto(uri)
                        ids = listOf(ids, id).filter(String::isNotEmpty).joinToString(",")
                        imported = listOf(imported, id).filter(String::isNotEmpty).joinToString(",")
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { error = "有照片无法读取。请选择受支持且小于 32 MB 的图片。" }
                }
            } finally { after(); busy = false }
        }
    }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(12)) {
        import(it)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = pendingCamera?.let { model.cameraFile(it) }
        pendingCamera = null
        if (success && file != null) import(listOf(Uri.fromFile(file))) { file.delete() }
        else file?.delete()
    }

    fun discard() {
        imported.split(',').filter(String::isNotEmpty).forEach { model.photo(it).delete() }
        close()
    }

    BackHandler { if (!busy) discard() }
    val colors = MaterialTheme.colorScheme
    Scaffold(containerColor = colors.background, modifier = Modifier.imePadding(),
        topBar = { CatalogTopBar(when {
            item != null -> "编辑布料"
            template != null -> "复制布料资料"
            else -> "新增布料"
        }, ::discard, backEnabled = !busy) },
        bottomBar = { Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center) {
            CatalogPrimaryButton(enabled = !busy && name.isNotBlank() && thresholdValid && sizeValid &&
                (item != null || unknown || entered != null), shape = catalogShape,
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(min = 48.dp), onClick = {
                busy = true
                error = null
                val fabric = Fabric(item?.id ?: 0L, name.trim(), category, type, location.trim(), aliases.trim(),
                    unit, if (item != null) item.remaining else entered, dimensions.trim(), notes.trim(), ids, lowStockAt,
                    widthMm = widthMm, lengthMm = lengthMm, tags = normalizeTags(tags), origin = origin)
                scope.launch {
                    try {
                        model.dao.save(fabric)
                        val kept = ids.split(',').toSet()
                        imported.split(',').filter { it.isNotEmpty() && it !in kept }.forEach { model.photo(it).delete() }
                        if (item == null) model.preference("default-unit", unit)
                        close()
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { error = "保存失败，请重试。" }
                    finally { busy = false }
                }
            }) { Text(if (busy) "处理中…" else "保存") }
        } }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 592.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val photoFrame = Modifier.fillMaxWidth().heightIn(min = 116.dp)
                    .photoStitches(colors.primary.copy(alpha = 0.62f)).padding(6.dp)
                val cover = photoIds.firstOrNull()
                if (cover != null) FabricImage(model, cover, "布料封面", photoFrame.height(164.dp).clip(catalogShape))
                else Surface(photoFrame, shape = catalogShape, color = colors.surfaceVariant) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        CatalogIcon(R.drawable.ic_photo, modifier = Modifier.size(30.dp))
                        Spacer(Modifier.height(6.dp))
                        Text("布料照片（选填）", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CatalogSecondaryButton(modifier = Modifier.weight(1f), enabled = !busy && photoIds.size < 12,
                        onClick = {
                            val file = model.cameraFile()
                            try {
                                pendingCamera = file.name
                                camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
                            } catch (_: Exception) {
                                pendingCamera = null
                                file.delete()
                                error = "设备没有可用的相机应用，可从相册选图。"
                            }
                        }) {
                        CatalogIcon(R.drawable.ic_camera, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("拍照")
                    }
                    CatalogSecondaryButton(modifier = Modifier.weight(1f), enabled = !busy && photoIds.size < 12,
                        onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        CatalogIcon(R.drawable.ic_photo, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("相册")
                    }
                }
                if (photoIds.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    photoIds.forEachIndexed { index, id ->
                        CatalogPanel(shape = catalogShape) {
                            Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                FabricImage(model, id, "照片 ${index + 1}", Modifier.size(54.dp).clip(catalogShape))
                                Row {
                                    TextButton(enabled = !busy && index > 0, contentPadding = PaddingValues(4.dp), onClick = {
                                        ids = (listOf(id) + photoIds.filterNot { it == id }).joinToString(",")
                                    }) { Text(if (index == 0) "封面" else "设封面") }
                                    TextButton(enabled = !busy, contentPadding = PaddingValues(4.dp), onClick = {
                                        ids = photoIds.filterNot { it == id }.joinToString(",")
                                    }) { Text("移除") }
                                }
                            }
                        }
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = colors.error) }
                CatalogInput(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("布料名称") }, singleLine = true)
                CatalogFieldChoice("来源", fabricOrigins, origin) {
                    if (origin != it) { origin = it; type = "" }
                }
                CatalogFieldChoice("分类", (prefs.categories() + category).distinct(), category,
                    addLabel = "＋ 快捷添加分类", add = { categoryName = ""; addingGroup = true }) {
                    if (category != it) { category = it; type = "" }
                }
                CatalogFieldChoice("类型", (listOf("") + prefs.types(origin, category) + type).distinct(), type,
                    addLabel = "＋ 快捷添加类型", add = { categoryName = ""; addingGroup = false }) { type = it }
                if (item == null) {
                    CatalogFieldChoice("计量单位", Measure.entries.map(Measure::label), measure.label) { label ->
                        val next = Measure.entries.first { it.label == label }.name
                        if (unit != next) {
                            unit = next
                            quantity = ""
                            cm = false
                            enterAreaDirectly = false
                            threshold = ""
                        }
                    }
                    if (measure == Measure.METRE) FilterChip(cm, { cm = !cm; quantity = "" },
                        label = { Text("按厘米录入") })
                    if (areaInput) {
                        AreaQuantityFields(enterAreaDirectly, { direct ->
                            if (direct && quantity.isBlank()) entered?.let { quantity = Measure.AREA.format(it) }
                            enterAreaDirectly = direct
                        }, areaCm, { inCm ->
                            areaLength = convertDimension(areaLength, inCm)
                            areaWidth = convertDimension(areaWidth, inCm)
                            areaCm = inCm
                        }, areaLength, { areaLength = it }, areaWidth, { areaWidth = it }, quantity, { quantity = it })
                    } else QuantityField(quantity, { quantity = it }, "余量（${if (cm) "厘米" else measure.quantityLabel}）",
                        !unknown && entered == null, modifier = Modifier.fillMaxWidth())
                    if (measure == Measure.PIECE && !useDimensions) {
                        Row {
                            TextButton(onClick = {
                                val value = entered ?: 0L
                                quantity = (value - 1).coerceAtLeast(0).toString()
                            }) { Text("−") }
                            TextButton(onClick = {
                                val value = entered ?: 0L
                                if (value < Long.MAX_VALUE) quantity = (value + 1).toString()
                            }) { Text("+") }
                        }
                    }
                }
                if (!sizeValid) Text("请核对长宽。面积库存的长宽乘积不能超过当前余量。", color = colors.error)
                CatalogSecondaryButton(onClick = { showExtras = !showExtras }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (showExtras) "收起补充资料" else "展开补充资料")
                }
                if (showExtras) {
                    CatalogInput(location, { location = it }, Modifier.fillMaxWidth(), label = { Text("存放位置（选填）") }, singleLine = true)
                    val locations = (prefs.values("locations") + occupiedLocations).filter(String::isNotBlank).distinct().sorted()
                    if (locations.isNotEmpty()) Choice("常用位置", locations, location) { location = it }
                    if (!useDimensions) {
                        QuantityField(width, { width = it }, "幅宽或单块宽度（厘米）",
                            width.isNotBlank() && widthMm == null, modifier = Modifier.fillMaxWidth())
                        if (!measure.isLength) QuantityField(length, { length = it }, "剩余或单块长度（厘米）",
                            length.isNotBlank() && lengthMm == null, modifier = Modifier.fillMaxWidth())
                    }
                    CatalogInput(tags, { tags = it }, Modifier.fillMaxWidth(), label = { Text("标签（逗号分隔）") }, singleLine = true)
                    CatalogInput(aliases, { aliases = it }, Modifier.fillMaxWidth(), label = { Text("型号或别名（选填）") }, singleLine = true)
                    CatalogInput(dimensions, { dimensions = it }, Modifier.fillMaxWidth(), label = { Text("尺寸说明（选填）") },
                        placeholder = { Text("可记不规则形状和原始尺寸") }, singleLine = true)
                    CatalogInput(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("备注（选填）") })
                    QuantityField(threshold, { threshold = it }, "低库存提醒（${measure.quantityLabel}，选填）", !thresholdValid,
                        modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
    addingGroup?.let { group ->
        val label = if (group) "分类" else "类型"
        val live = model.prefs()
        val available = if (group) live.categories() + category else live.types(origin, category) + type
        val value = categoryName.trim()
        val valid = validCategory(value) && available.none { it.equals(value, ignoreCase = true) }
        CatalogDialog(onDismissRequest = { addingGroup = null }, title = { Text("添加$label") },
            text = {
                CatalogInput(categoryName, { categoryName = it.take(60) }, singleLine = true,
                    label = { Text("${label}名称") },
                    supportingText = { Text(if (group) "保存后加入分类列表并选中。" else "加入「$origin · $category」并选中。") })
            },
            confirmButton = {
                CatalogPrimaryButton(enabled = valid, onClick = {
                    val current = model.prefs()
                    if (group) {
                        model.preference(CUSTOM_CATEGORY_KEY, JSONArray(current.values(CUSTOM_CATEGORY_KEY) + value))
                        category = value
                        type = ""
                    } else {
                        model.preference(typePreference(origin, category), JSONArray(current.types(origin, category) + value))
                        type = value
                    }
                    addingGroup = null
                }) { Text("添加并选中") }
            },
            dismissButton = { TextButton(onClick = { addingGroup = null }) { Text("取消") } })
    }
}
