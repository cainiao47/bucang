package io.github.cainiao47.bucang

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.DateFormat
import java.text.Collator
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val inventoryModel: InventoryModel by viewModels()

    override fun onStart() {
        super.onStart()
        inventoryModel.backupOnOpen()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val design = inventoryModel.catalogDesign()
        setContent {
            val model = inventoryModel
            val prefs by model.settings.collectAsState()
            val dark = when (prefs.optString("mode")) {
                "浅色" -> false
                "深色" -> true
                else -> isSystemInDarkTheme()
            }
            val theme = CatalogTheme.fromLabel(prefs.optString("palette"))
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            val entries by model.inventory.collectAsState()
            val colors = remember(theme, dark, prefs) { design.colors(catalogColors(theme, dark, prefs.customPalette())) }
            val motion = prefs.optBoolean("motion", true)
            MaterialTheme(colorScheme = colors, shapes = design.shapes) {
              CompositionLocalProvider(LocalCatalogMotion provides motion, LocalCatalogDesign provides design) {
                Crossfade(targetState = entries != null,
                    animationSpec = tween(if (motion) 200 else 0, easing = catalogMotionEasing),
                    label = "inventoryStartup") { ready ->
                    if (ready) InventoryScreen(model, prefs, entries.orEmpty()) {
                        startActivity(Intent.makeRestartActivityTask(componentName))
                    }
                    else CatalogLaunchScreen()
                }
              }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun InventoryScreen(model: InventoryModel, prefs: JSONObject, entries: List<Fabric>, restart: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var filters by rememberSaveable(stateSaver = CatalogFilters.Saver) { mutableStateOf(CatalogFilters()) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var markedIds by rememberSaveable { mutableStateOf(longArrayOf()) }
    var showBatch by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var recycleBin by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var copyingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var usingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var historyId by rememberSaveable { mutableStateOf<Long?>(null) }
    val gridState = rememberLazyGridState()
    val grid = prefs.optBoolean("catalog-grid", false)
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val inventory = remember(entries) { entries.filterNot(Fabric::trashed) }
    val selected = inventory.firstOrNull { it.id == selectedId }
    val nameOrder = remember { Collator.getInstance(Locale.SIMPLIFIED_CHINESE) }
    val visible = remember(inventory, query, filters, nameOrder) { filters.matching(inventory, query, nameOrder) }
    val activeFilters = remember(filters) { filters.removable() }
    val motion = LocalCatalogMotion.current
    val design = LocalCatalogDesign.current

    val visibleIds = remember(visible) { visible.map(Fabric::id).toSet() }
    val selectedIds = remember(visibleIds, markedIds) { markedIds.filter { it in visibleIds }.toSet() }
    fun leaveSelection() {
        selecting = false
        markedIds = longArrayOf()
    }
    fun toggleSelection(id: Long) {
        markedIds = (if (id in selectedIds) selectedIds - id else selectedIds + id).toLongArray()
    }
    LaunchedEffect(visibleIds) { markedIds = markedIds.filter { it in visibleIds }.toLongArray() }

    if (recycleBin) {
        RecycleBinScreen(model, entries.filter(Fabric::trashed)) { recycleBin = false }
        return
    }
    if (settings) {
        BackHandler { settings = false }
        SettingsScreen(model, prefs, inventory, restart) { settings = false }
        return
    }
    editingId?.let { id ->
        val item = inventory.firstOrNull { it.id == id }
        val template = inventory.firstOrNull { it.id == copyingId }
        if ((id == 0L && (copyingId == null || template != null)) || item != null) {
            key(id, copyingId) {
                FabricForm(model, prefs, item, inventory.map { it.location }, template) {
                    editingId = null
                    copyingId = null
                }
            }
            return
        }
    }
    BackHandler(enabled = selecting && !showBatch) { leaveSelection() }

    val background by model.catalogBackground.options.collectAsState()
    val showsBackground = background.enabled && background.hasImage && background.opacity > 0
    Scaffold(containerColor = MaterialTheme.colorScheme.background, snackbarHost = { SnackbarHost(snack) },
        floatingActionButton = { if (!selecting) StitchAddButton(motion) { copyingId = null; editingId = 0L } }, topBar = {
        TopAppBar(title = { if (selecting) Text("已选 ${selectedIds.size} 项") else CatalogTitle() },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background), actions = {
            if (selecting) {
                TextButton(onClick = { showBatch = true }, enabled = selectedIds.isNotEmpty()) { Text("批量操作") }
                TextButton(onClick = ::leaveSelection) { Text("取消") }
            } else {
                Row(Modifier.padding(end = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftCatalogIconButton(motion, onClick = { recycleBin = true }) { Icon(Icons.Default.Delete, "回收站") }
                    SoftCatalogIconButton(motion, onClick = { selectedId = null; settings = true }) {
                        Icon(Icons.Default.Settings, "设置")
                    }
                }
            }
        })
    }) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val catalogInset = 16.dp
            val wide = maxWidth - catalogInset * 2 >= 760.dp && LocalDensity.current.fontScale < 1.5f
            val canUseGrid = maxWidth >= 328.dp && LocalDensity.current.fontScale < 1.3f
            val inlineFilter = maxWidth >= 360.dp && LocalDensity.current.fontScale < 1.2f
            val showGrid = grid && canUseGrid
            val catalogEndInset = if (wide) 0.dp else catalogInset
            Row(Modifier.fillMaxSize().padding(end = if (wide) catalogInset else 0.dp),
                horizontalArrangement = Arrangement.spacedBy(catalogInset)) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Row(Modifier.fillMaxWidth().padding(start = catalogInset, end = catalogEndInset, top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        CatalogSearch(query, { query = it }, Modifier.weight(1f), motion)
                        if (inlineFilter) CatalogFilterButton(activeFilters.size, Modifier, motion) { showFilters = true }
                    }
                    if (canUseGrid) CatalogViewSwitch(showGrid, motion, Modifier.fillMaxWidth()
                        .padding(start = catalogInset, end = catalogEndInset, top = 10.dp)) {
                        model.preference("catalog-grid", it)
                    }
                    FlowRow(Modifier.fillMaxWidth().padding(start = catalogInset, end = catalogEndInset).padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (!inlineFilter) CatalogFilterButton(activeFilters.size, Modifier.align(Alignment.CenterVertically), motion) {
                            showFilters = true
                        }
                        Text("${visible.size} 项", Modifier.align(Alignment.CenterVertically),
                            style = MaterialTheme.typography.bodySmall)
                        if (!selecting && visible.isNotEmpty()) {
                            TextButton(onClick = { selectedId = null; selecting = true }) { Text("多选") }
                        }
                    }
                    if (activeFilters.isNotEmpty()) androidx.compose.foundation.lazy.LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(start = catalogInset, end = catalogEndInset),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(activeFilters.size) { index ->
                            val (label, remaining) = activeFilters[index]
                            CatalogFilterToken(label) { filters = remaining }
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        CatalogBackgroundLayer(model.catalogBackground, background, Modifier.matchParentSize())
                        LazyVerticalGrid(if (showGrid) GridCells.Adaptive(148.dp) else GridCells.Fixed(1), state = gridState,
                            verticalArrangement = Arrangement.spacedBy(if (design == CatalogDesign.Warm && !showGrid) 6.dp else 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(start = catalogInset, end = if (wide) 10.dp else catalogEndInset,
                                top = 10.dp, bottom = if (selecting) 12.dp else 86.dp),
                            modifier = Modifier.fillMaxSize()) {
                            if (visible.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                                val hint = if (inventory.isEmpty()) "还没有布料。点右下角新增。" else "没有符合条件的布料。"
                                if (showsBackground) Surface(shape = catalogShape, color = MaterialTheme.colorScheme.surface) {
                                    Text(hint, Modifier.padding(12.dp))
                                } else Text(hint)
                            }
                            if (selecting && visible.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                                val toggleAll = {
                                    markedIds = if (selectedIds.size == visibleIds.size) longArrayOf() else visibleIds.toLongArray()
                                }
                                val label = if (selectedIds.size == visibleIds.size) "取消全选" else "全选当前结果"
                                if (showsBackground) CatalogSecondaryButton(onClick = toggleAll) { Text(label) }
                                else TextButton(onClick = toggleAll) { Text(label) }
                            }
                            items(visible, key = { it.id }) { fabric ->
                                val position = if (motion) Modifier.animateItem(
                                    fadeInSpec = tween(150), placementSpec = tween(240, easing = catalogMotionEasing),
                                    fadeOutSpec = tween(120)) else Modifier
                                CatalogFabricCard(model, fabric, showGrid, selecting, fabric.id in selectedIds, motion, showsBackground,
                                    modifier = if (selecting) Modifier.semantics { this.selected = fabric.id in selectedIds }
                                        .then(position) else position,
                                    open = { if (selecting) toggleSelection(fabric.id) else selectedId = fabric.id },
                                    use = { usingId = fabric.id },
                                    more = {
                                        FabricActionsMenu(fabric, model, edit = { editingId = fabric.id },
                                            adjust = { usingId = fabric.id },
                                            copy = { copyingId = fabric.id; editingId = 0L },
                                            history = { historyId = fabric.id })
                                    })
                            }
                        }
                    }
                }
                if (wide) {
                    Surface(Modifier.weight(0.75f).fillMaxHeight(), color = MaterialTheme.colorScheme.surface,
                        shape = MaterialTheme.shapes.large) {
                        if (selected == null || selecting) Box(Modifier.padding(20.dp)) {
                            Text(if (selecting) "可批量移动位置或归档" else "选择一块布料查看详情")
                        }
                        else FabricDetails(selected, model, adjust = { usingId = selected.id },
                            source = inventory.firstOrNull { it.id == selected.sourceId },
                            openSource = { selectedId = selected.sourceId },
                            history = { historyId = selected.id }, showName = true, modifier = Modifier.padding(16.dp))
                    }
                }
            }
            if (showFilters) CatalogFilterPanel(filters, inventory, query, nameOrder, wide, motion, prefs, close = { showFilters = false }) {
                val changed = filters != it
                filters = it
                showFilters = false
                if (changed) gridState.requestScrollToItem(0)
            }
            if (!wide && !selecting && selected != null && usingId == null && historyId == null && editingId == null) {
                CatalogDialog(onDismissRequest = { selectedId = null }, title = { Text(selected.name) },
                    text = { FabricDetails(selected, model, adjust = { usingId = selected.id },
                        source = inventory.firstOrNull { it.id == selected.sourceId },
                        openSource = { selectedId = selected.sourceId },
                        history = { historyId = selected.id }) },
                    confirmButton = { TextButton(onClick = { selectedId = null }) { Text("关闭") } })
            }
        }
    }
    if (showBatch) {
        val selection = visible.filter { it.id in selectedIds }
        BatchInventoryDialog(model, selection, (prefs.values("locations") + inventory.map(Fabric::location)),
            dismiss = { showBatch = false }, completed = { count ->
                showBatch = false
                leaveSelection()
                scope.launch { snack.showSnackbar("已更新 $count 项") }
            })
    }
    inventory.firstOrNull { it.id == historyId }?.let { fabric ->
        key(fabric.id) {
            UsageHistoryDialog(fabric, model, inventory, openRelated = { selectedId = it; historyId = null }) { historyId = null }
        }
    }
    inventory.firstOrNull { it.id == usingId }?.let { fabric ->
        key(fabric.id) {
            StockDialog(fabric, model, prefs, close = { usingId = null }) { eventId, operation ->
                usingId = null
                if (operation == "USE") scope.launch {
                    if (snack.showSnackbar("已扣减库存", "撤销", withDismissAction = true,
                            duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
                        val reversed = try { model.dao.undo(eventId) }
                        catch (cancel: CancellationException) { throw cancel }
                        catch (_: Exception) { false }
                        snack.showSnackbar(if (reversed) "已撤销" else "库存已改变，无法撤销这次扣减")
                    }
                } else scope.launch { snack.showSnackbar("已${operationName(operation)}，余量已更新") }
            }
        }
    }
}

@Composable
internal fun FabricImage(model: InventoryModel, id: String, description: String, modifier: Modifier) {
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        AsyncImage(model = model.photo(id), contentDescription = description,
            modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FabricDetails(fabric: Fabric, model: InventoryModel, adjust: () -> Unit,
                          source: Fabric?, openSource: () -> Unit,
                          history: () -> Unit, modifier: Modifier = Modifier, showName: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val scope = rememberCoroutineScope()
    var photo by rememberSaveable(fabric.id) { mutableStateOf<String?>(null) }
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (showName) Text(fabric.name, style = type.headlineSmall)
        val category = listOf(fabric.origin, fabric.category, fabric.type).filter(String::isNotBlank).joinToString(" · ")
        if (category.isNotEmpty()) Text(category, style = type.bodyMedium, color = colors.onSurfaceVariant)
        Surface(color = colors.primaryContainer, contentColor = colors.onPrimaryContainer,
            shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val status = when {
                    fabric.trashed -> " · 回收站"
                    fabric.archived -> " · 已归档"
                    fabric.isLowStock -> " · 低库存"
                    else -> ""
                }
                Text("库存余量$status", style = type.labelMedium)
                Text(fabric.balance, style = type.headlineSmall, fontWeight = FontWeight.SemiBold)
                if (fabric.location.isNotBlank()) Text(fabric.location, style = type.bodyMedium)
            }
        }
        val thumbnails = fabric.photoIds
        if (thumbnails.isNotEmpty()) androidx.compose.foundation.lazy.LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(thumbnails.size) { index ->
                val id = thumbnails[index]
                FabricImage(model, id, "照片 ${index + 1}，点按查看大图",
                    Modifier.size(68.dp).clip(catalogShape).clickable { photo = id })
            }
        }
        if (!fabric.archived && !fabric.trashed) CatalogPrimaryButton(onClick = adjust, modifier = Modifier.fillMaxWidth()) {
            Text(if (fabric.remaining == null) "补录余量" else "管理余量")
        }
        CatalogSecondaryButton(onClick = history, modifier = Modifier.fillMaxWidth()) { Text("使用记录") }
        val facts = listOf("型号或别名" to fabric.aliases,
            "结构化尺寸" to listOfNotNull(fabric.widthMm?.let { "宽 ${formatCm(it)} cm" },
                fabric.lengthMm?.let { "长 ${formatCm(it)} cm" }).joinToString(" · "),
            "尺寸说明" to fabric.dimensions, "标签" to fabric.tags,
            "低库存提醒" to fabric.lowStockAt?.let { "${fabric.measure.format(it)} ${fabric.measure.quantityLabel}" }.orEmpty(),
            "备注" to fabric.notes).filter { it.second.isNotBlank() }
        if (facts.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            facts.forEach { (label, value) ->
                Column {
                    Text(label, style = type.labelMedium, color = colors.onSurfaceVariant)
                    Text(value, style = type.bodyMedium, color = colors.onSurface)
                }
            }
        }
        if (source != null) CatalogSecondaryButton(onClick = openSource) { Text("查看来源 · ${source.name}") }
    }
    val photos = fabric.photoIds
    val motion = LocalCatalogMotion.current
    photo?.takeIf { it in photos }?.let { id ->
        val pager = rememberPagerState(initialPage = photos.indexOf(id), pageCount = { photos.size })
        val previewHeight = (LocalConfiguration.current.screenHeightDp / 2).coerceIn(100, 360).dp
        CatalogDialog(onDismissRequest = { photo = null }, title = { Text("布料照片 ${pager.currentPage + 1} / ${photos.size}") },
            text = {
                Column {
                    HorizontalPager(pager, Modifier.fillMaxWidth().height(previewHeight)) { index ->
                        AsyncImage(model.photo(photos[index]), "布料大图 ${index + 1}", Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit)
                    }
                    if (photos.size > 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(enabled = pager.currentPage > 0, onClick = {
                            scope.launch {
                                val page = (pager.targetPage - 1).coerceAtLeast(0)
                                if (motion) pager.animateScrollToPage(page, animationSpec = tween(215, easing = catalogMotionEasing))
                                else pager.scrollToPage(page)
                            }
                        }) { Text("上一张") }
                        TextButton(enabled = pager.currentPage < photos.lastIndex, onClick = {
                            scope.launch {
                                val page = (pager.targetPage + 1).coerceAtMost(photos.lastIndex)
                                if (motion) pager.animateScrollToPage(page, animationSpec = tween(215, easing = catalogMotionEasing))
                                else pager.scrollToPage(page)
                            }
                        }) { Text("下一张") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { photo = null }) { Text("关闭") } })
    }
}



internal fun operationName(value: String) = when (value) {
    "USE" -> "用布"
    "ADD" -> "补货"
    "COUNT" -> "盘点"
    "SPLIT" -> "拆分余料"
    "FINISH" -> "用完"
    else -> "撤销"
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun StockDialog(fabric: Fabric, model: InventoryModel, prefs: JSONObject, close: () -> Unit,
                        saved: (Long, String) -> Unit) {
    var operation by rememberSaveable { mutableStateOf(if ((fabric.remaining ?: 0L) > 0) "USE" else
        if (fabric.remaining == null) "COUNT" else "ADD") }
    var input by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var showNote by rememberSaveable { mutableStateOf(false) }
    var notePhoto by rememberSaveable { mutableStateOf<String?>(null) }
    var importingPhoto by remember { mutableStateOf(false) }
    var directArea by rememberSaveable { mutableStateOf(false) }
    var areaInCm by rememberSaveable { mutableStateOf(true) }
    var areaLength by rememberSaveable { mutableStateOf("") }
    var areaWidth by rememberSaveable { mutableStateOf("") }
    var cm by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf(false) }
    val measure = fabric.measure
    val areaFromDimensions = measure == Measure.AREA && !directArea
    val quantity = when {
        operation == "FINISH" -> 0L
        areaFromDimensions -> areaOfDimensions(areaLength, areaWidth, areaInCm)
        else -> measure.parse(input, cm)
    }
    val result = quantity?.let { adjustedBalance(fabric.remaining, it, operation) }
    val hasQuantity = if (areaFromDimensions) areaLength.isNotBlank() || areaWidth.isNotBlank() else input.isNotBlank()
    val scope = rememberCoroutineScope()
    val blocked = busy || importingPhoto
    LaunchedEffect(notePhoto) {
        if (notePhoto?.let { !model.usageDraft(it).isFile } == true) notePhoto = null
    }
    fun discard() {
        notePhoto?.let { model.usageDraft(it).delete() }
        notePhoto = null
        close()
    }
    val body: @Composable () -> Unit = {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("当前余量 ${fabric.balance}")
            val operations = listOf("USE", "ADD", "COUNT", "FINISH").filter {
                fabric.remaining != null || it == "COUNT" || it == "FINISH"
            }
            Choice("操作", operations.map(::operationName), operationName(operation)) { title ->
                val selected = operations.first { operationName(it) == title }
                if (selected != operation) {
                    operation = selected
                    input = ""
                    areaLength = ""
                    areaWidth = ""
                    directArea = false
                    cm = false
                    error = false
                }
            }
            if (operation != "FINISH") {
                val quick = prefs.optString("quick-${measure.name}").split(',')
                    .map(String::trim).distinct()
                    .filter { (measure.parse(it) ?: 0L) > 0 }.ifEmpty { measure.suggestions }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    quick.forEach { amount ->
                        FilterChip(selected = !cm && !areaFromDimensions && input == amount,
                            onClick = { cm = false; directArea = true; input = amount; error = false },
                            enabled = !blocked && measure.parse(amount)?.let {
                                adjustedBalance(fabric.remaining, it, operation)
                            } != null,
                            label = { Text("$amount ${measure.quantityLabel}") })
                    }
                }
                if (measure == Measure.METRE) FilterChip(cm, { cm = !cm; input = "" }, label = { Text("按厘米输入") })
                if (measure == Measure.AREA) {
                    AreaQuantityFields(directArea, { directArea = it; error = false }, areaInCm, { inCm ->
                        areaLength = convertDimension(areaLength, inCm)
                        areaWidth = convertDimension(areaWidth, inCm)
                        areaInCm = inCm
                        error = false
                    }, areaLength, { areaLength = it; error = false }, areaWidth, { areaWidth = it; error = false },
                        input, { input = it; error = false })
                } else QuantityField(input, { input = it; error = false },
                    "用量（${if (cm) "厘米" else measure.quantityLabel}）", input.isNotBlank() && result == null)
            }
            if (result != null) Surface(color = MaterialTheme.colorScheme.primaryContainer,
                shape = catalogShape, modifier = Modifier.fillMaxWidth()) {
                Text("操作后余量 · ${measure.format(result)} ${measure.quantityLabel}", Modifier.padding(12.dp),
                    style = MaterialTheme.typography.titleMedium)
            }
            if (operation == "USE") {
                if (showNote) CatalogInput(note, { note = it.take(500) }, Modifier.fillMaxWidth(),
                    label = { Text("用途或项目（选填）") }, minLines = 1, maxLines = 3)
                else TextButton(onClick = { showNote = true }) { Text("添加用途备注") }
                UsagePhotoField(model, notePhoto, existing = null, enabled = !busy,
                    busy = { importingPhoto = it },
                    changed = { notePhoto = it },
                    remove = {
                        notePhoto?.let { model.usageDraft(it).delete() }
                        notePhoto = null
                    })
            }
            if (hasQuantity && result == null) Text("请输入有效数值，并核对计量精度和库存上限。")
            if (error) Text("库存更新失败，请检查当前余量后重试。", color = MaterialTheme.colorScheme.error)
        }
    }
    val confirm: @Composable () -> Unit = {
        CatalogPrimaryButton(enabled = result != null && !blocked, onClick = {
            busy = true
            val action = if (operation == "FINISH") "COUNT" else operation
            scope.launch {
                try {
                    val resultId = model.adjustWithPhoto(fabric, requireNotNull(quantity), action,
                        if (action == "USE") note else "", notePhoto)
                    if (resultId != null) {
                        if (action != "USE") notePhoto?.let { model.usageDraft(it).delete() }
                        notePhoto = null
                        saved(resultId, action)
                    } else error = true
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { error = true }
                finally { busy = false }
            }
        }) { Text(if (fabric.remaining == null && operation == "COUNT") "保存余量" else "确认${operationName(operation)}") }
    }
    val title = "管理余量 · ${fabric.name}"
    val motion = LocalCatalogMotion.current
    if (LocalConfiguration.current.screenWidthDp < 760 && motion) {
        val canDismiss by rememberUpdatedState(!blocked)
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || canDismiss })
        ModalBottomSheet(onDismissRequest = { if (canDismiss) discard() }, sheetState = sheetState,
            shape = catalogSheetShape, containerColor = MaterialTheme.colorScheme.catalogSheetColor,
            tonalElevation = 0.dp) {
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Box(Modifier.weight(1f, fill = false).padding(vertical = 12.dp)) { body() }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    confirm()
                    TextButton(onClick = ::discard, enabled = !blocked) { Text("取消") }
                }
            }
        }
    } else CatalogDialog(onDismissRequest = { if (!blocked) discard() },
        title = { Text(title) }, text = body, confirmButton = confirm,
        dismissButton = { TextButton(onClick = ::discard, enabled = !blocked) { Text("取消") } })
}

@Composable
internal fun Choice(label: String, options: List<String>, chosen: String, select: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        CatalogChoiceAnchor(onClick = { open = true }) { Text("$label · ${chosen.ifEmpty { "未选" }}") }
        CatalogMenu(open, { open = false }) {
            for (option in options) DropdownMenuItem(text = { Text(option.ifEmpty { "未选" }) }, onClick = {
                select(option)
                open = false
            })
        }
    }
}

@Composable
internal fun QuantityField(value: String, change: (String) -> Unit, label: String, error: Boolean = false,
                           modifier: Modifier = Modifier) {
    CatalogInput(value, change, modifier, label = { Text(label) }, singleLine = true, isError = error,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
}
