package io.github.cainiao47.bucang

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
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
import androidx.lifecycle.viewmodel.compose.viewModel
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val model: InventoryModel = viewModel()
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
            val colors = remember(theme, dark, prefs) { catalogColors(theme, dark, prefs.customPalette()) }
            MaterialTheme(colorScheme = colors) {
                Crossfade(targetState = entries != null,
                    animationSpec = tween(if (prefs.optBoolean("motion", true)) 200 else 0),
                    label = "inventoryStartup") { ready ->
                    if (ready) InventoryScreen(model, prefs, entries.orEmpty())
                    else CatalogLaunchScreen()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun InventoryScreen(model: InventoryModel, prefs: JSONObject, entries: List<Fabric>) {
    var query by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("在库与待测量") }
    var category by rememberSaveable { mutableStateOf("全部") }
    var storage by rememberSaveable { mutableStateOf("全部") }
    var unitFilter by rememberSaveable { mutableStateOf("全部") }
    var tagFilter by rememberSaveable { mutableStateOf("") }
    var minimumWidth by rememberSaveable { mutableStateOf("") }
    var minimumLength by rememberSaveable { mutableStateOf("") }
    var order by rememberSaveable { mutableStateOf("最新录入") }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var markedIds by rememberSaveable { mutableStateOf(longArrayOf()) }
    var showBatch by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var copyingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var usingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var historyId by rememberSaveable { mutableStateOf<Long?>(null) }
    val gridState = rememberLazyGridState()
    val grid = prefs.optBoolean("catalog-grid", false)
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val selected = entries.firstOrNull { it.id == selectedId }
    val nameOrder = remember { Collator.getInstance(Locale.SIMPLIFIED_CHINESE) }
    val visible = remember(entries, query, category, storage, status, unitFilter, order, tagFilter, minimumWidth, minimumLength) {
        val terms = query.trim().split(Regex("\\s+")).filter(String::isNotBlank)
        val minW = centimetres(minimumWidth)
        val minL = centimetres(minimumLength)
        val matches = entries.filter { fabric ->
            val balanceMatches = when (status) {
                "已归档" -> fabric.archived
                "已用完" -> !fabric.archived && fabric.remaining == 0L
                "待测量" -> !fabric.archived && fabric.remaining == null
                "低库存" -> !fabric.archived && fabric.isLowStock
                "全部未归档" -> !fabric.archived
                "废纸篓" -> fabric.trashed
                else -> !fabric.archived && fabric.remaining != 0L
            }
            (fabric.trashed == (status == "废纸篓")) && balanceMatches &&
                (minimumWidth.isBlank() || minW != null) && (minimumLength.isBlank() || minL != null) &&
                fabric.fitsDimensions(minW, minL) &&
                (tagFilter.isBlank() || fabric.tags.split('、').any { it.equals(tagFilter, true) }) &&
                (category == "全部" || fabric.category == category) &&
                (storage == "全部" || fabric.location == storage) &&
                (unitFilter == "全部" || fabric.measure.label == unitFilter) && terms.all { term ->
                    listOf(fabric.name, fabric.category, fabric.type, fabric.location, fabric.aliases, fabric.notes,
                        fabric.tags, fabric.dimensions)
                        .any { it.contains(term, ignoreCase = true) }
                }
        }
        when (order) {
            "名称" -> matches.sortedWith { left, right -> nameOrder.compare(left.name, right.name) }
            "低库存优先" -> matches.sortedByDescending(Fabric::isLowStock)
            else -> matches
        }
    }
    val activeFilters = listOfNotNull(
        category.takeUnless { it == "全部" }?.let { "分类 · $it" to { category = "全部" } },
        storage.takeUnless { it == "全部" }?.let { "位置 · $it" to { storage = "全部" } },
        unitFilter.takeUnless { it == "全部" }?.let { "单位 · $it" to { unitFilter = "全部" } },
        status.takeUnless { it == "在库与待测量" }?.let { it to { status = "在库与待测量" } },
        order.takeUnless { it == "最新录入" }?.let { it to { order = "最新录入" } },
        tagFilter.takeIf(String::isNotBlank)?.let { "标签 · $it" to { tagFilter = "" } },
        minimumWidth.takeIf(String::isNotBlank)?.let { "宽 ≥ $it cm" to { minimumWidth = "" } },
        minimumLength.takeIf(String::isNotBlank)?.let { "长 ≥ $it cm" to { minimumLength = "" } },
    )
    val filtersActive = activeFilters.isNotEmpty()
    val knownTags = remember(entries) { entries.flatMap { it.tags.split('、') }.filter(String::isNotBlank).distinct().sorted() }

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

    if (settings) {
        BackHandler { settings = false }
        SettingsScreen(model, prefs, entries) { settings = false }
        return
    }
    editingId?.let { id ->
        val item = entries.firstOrNull { it.id == id }
        val template = entries.firstOrNull { it.id == copyingId }
        if ((id == 0L && (copyingId == null || template != null)) || item != null) {
            key(id, copyingId) {
                FabricForm(model, prefs, item, entries.map { it.location }, template) {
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
        floatingActionButton = { if (!selecting) StitchAddButton { copyingId = null; editingId = 0L } }, topBar = {
        TopAppBar(title = { if (selecting) Text("已选 ${selectedIds.size} 项") else CatalogTitle() },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), actions = {
            if (selecting) {
                TextButton(onClick = { showBatch = true }, enabled = selectedIds.isNotEmpty()) { Text("批量操作") }
                TextButton(onClick = ::leaveSelection) { Text("取消") }
            } else {
                Surface(Modifier.padding(end = 16.dp), shape = RoundedCornerShape(11.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant, shadowElevation = 2.dp) {
                    IconButton(onClick = { settings = true }) { Icon(Icons.Default.Settings, "设置") }
                }
            }
        })
    }) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val catalogInset = 16.dp
            val wide = maxWidth - catalogInset * 2 >= 760.dp && LocalDensity.current.fontScale < 1.5f
            val spacious = LocalDensity.current.fontScale < 1.3f
            val catalogEndInset = if (wide) 0.dp else catalogInset
            Row(Modifier.fillMaxSize().padding(end = if (wide) catalogInset else 0.dp),
                horizontalArrangement = Arrangement.spacedBy(catalogInset)) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    OutlinedTextField(query, { query = it },
                        Modifier.fillMaxWidth().padding(start = catalogInset, end = catalogEndInset),
                        placeholder = { Text("搜索布料、型号或位置") }, leadingIcon = { Icon(Icons.Default.Search, "搜索") },
                        shape = catalogShape, singleLine = true)
                    FlowRow(Modifier.fillMaxWidth().padding(start = catalogInset, end = catalogEndInset).padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(showFilters || filtersActive || order != "最新录入", { showFilters = !showFilters },
                            label = { Text("筛选") }, leadingIcon = {
                                CatalogIcon(R.drawable.ic_filter, modifier = Modifier.size(18.dp))
                            }, modifier = Modifier.align(Alignment.CenterVertically))
                        CatalogViewSwitch(grid) { model.preference("catalog-grid", it) }
                        Text("${visible.size} 项", Modifier.align(Alignment.CenterVertically),
                            style = MaterialTheme.typography.bodySmall)
                        if (!selecting && visible.isNotEmpty() && status != "废纸篓") {
                            TextButton(onClick = { selectedId = null; selecting = true }) { Text("多选") }
                        }
                    }
                    if (activeFilters.isNotEmpty()) androidx.compose.foundation.lazy.LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(start = catalogInset, end = catalogEndInset),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(activeFilters.size) { index ->
                            val (label, clear) = activeFilters[index]
                            InputChip(selected = true, onClick = clear, label = { Text(label) }, trailingIcon = { Text("×") })
                        }
                    }
                    val filters: @Composable () -> Unit = {
                        Column(Modifier.padding(start = catalogInset, end = catalogEndInset)
                            .heightIn(max = 176.dp).verticalScroll(rememberScrollState())) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Choice("分类", listOf("全部") + fabricTypes.keys, category) { category = it }
                                Choice("位置", listOf("全部") + entries.map { it.location }.filter(String::isNotBlank).distinct().sorted(),
                                    storage) { storage = it }
                                Choice("状态", listOf("在库与待测量", "低库存", "已用完", "待测量", "全部未归档", "已归档", "废纸篓"),
                                    status) { status = it; if (it == "废纸篓") leaveSelection() }
                                Choice("单位", listOf("全部") + Measure.entries.map(Measure::label), unitFilter) { unitFilter = it }
                                if (knownTags.isNotEmpty()) Choice("标签", (listOf("") + knownTags),
                                    tagFilter) { tagFilter = it }
                                Choice("排序", listOf("最新录入", "名称", "低库存优先"), order) { order = it }
                                if (filtersActive || order != "最新录入") TextButton(onClick = {
                                    category = "全部"
                                    storage = "全部"
                                    unitFilter = "全部"
                                    status = "在库与待测量"
                                    order = "最新录入"
                                    tagFilter = ""
                                    minimumWidth = ""
                                    minimumLength = ""
                                }) { Text("重置") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                QuantityField(minimumWidth, { minimumWidth = it }, "最小宽度 cm",
                                    minimumWidth.isNotBlank() && centimetres(minimumWidth) == null, Modifier.weight(1f))
                                QuantityField(minimumLength, { minimumLength = it }, "最小长度 cm",
                                    minimumLength.isNotBlank() && centimetres(minimumLength) == null, Modifier.weight(1f))
                            }
                        }
                    }
                    if (prefs.optBoolean("motion", true)) AnimatedVisibility(showFilters) { filters() }
                    else if (showFilters) filters()
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        CatalogBackgroundLayer(model.catalogBackground, background, Modifier.matchParentSize())
                        LazyVerticalGrid(if (grid && spacious) GridCells.Adaptive(148.dp) else GridCells.Fixed(1), state = gridState,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(start = catalogInset, end = catalogEndInset,
                                top = 4.dp, bottom = if (selecting) 8.dp else 86.dp),
                            modifier = Modifier.fillMaxSize()) {
                            if (visible.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                                val hint = if (entries.isEmpty()) "还没有布料。点右下角新增。" else "没有符合条件的布料。"
                                if (showsBackground) Surface(shape = catalogShape, color = MaterialTheme.colorScheme.surface) {
                                    Text(hint, Modifier.padding(12.dp))
                                } else Text(hint)
                            }
                            if (selecting && visible.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                                val toggleAll = {
                                    markedIds = if (selectedIds.size == visibleIds.size) longArrayOf() else visibleIds.toLongArray()
                                }
                                val label = if (selectedIds.size == visibleIds.size) "取消全选" else "全选当前结果"
                                if (showsBackground) FilledTonalButton(onClick = toggleAll) { Text(label) }
                                else TextButton(onClick = toggleAll) { Text(label) }
                            }
                            items(visible, key = { it.id }) { fabric ->
                                CatalogFabricCard(model, fabric, grid, selecting, fabric.id in selectedIds,
                                    modifier = if (selecting) Modifier.semantics { this.selected = fabric.id in selectedIds }
                                        else Modifier,
                                    open = { if (selecting) toggleSelection(fabric.id) else selectedId = fabric.id },
                                    use = { usingId = fabric.id })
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
                        else FabricDetails(selected, model, edit = { editingId = selected.id },
                            adjust = { usingId = selected.id }, copy = { copyingId = selected.id; editingId = 0L },
                            source = entries.firstOrNull { it.id == selected.sourceId },
                            openSource = { selectedId = selected.sourceId },
                            history = { historyId = selected.id }, showName = true, modifier = Modifier.padding(16.dp))
                    }
                }
            }
            if (!wide && !selecting && selected != null && usingId == null && historyId == null && editingId == null) {
                AlertDialog(onDismissRequest = { selectedId = null }, title = { Text(selected.name) },
                    text = { FabricDetails(selected, model, edit = { editingId = selected.id },
                        adjust = { usingId = selected.id }, copy = { copyingId = selected.id; editingId = 0L },
                        source = entries.firstOrNull { it.id == selected.sourceId },
                        openSource = { selectedId = selected.sourceId },
                        history = { historyId = selected.id }) },
                    confirmButton = { TextButton(onClick = { selectedId = null }) { Text("关闭") } })
            }
        }
    }
    if (showBatch) {
        val selection = visible.filter { it.id in selectedIds }
        BatchInventoryDialog(model, selection, (prefs.values("locations") + entries.map(Fabric::location)),
            dismiss = { showBatch = false }, completed = { count ->
                showBatch = false
                leaveSelection()
                scope.launch { snack.showSnackbar("已更新 $count 项") }
            })
    }
    entries.firstOrNull { it.id == historyId }?.let { fabric ->
        key(fabric.id) {
            UsageHistoryDialog(fabric, model, entries, openRelated = { selectedId = it; historyId = null }) { historyId = null }
        }
    }
    entries.firstOrNull { it.id == usingId }?.let { fabric ->
        key(fabric.id) {
            StockDialog(fabric, model, prefs, close = { usingId = null }) { eventId, operation ->
                usingId = null
                if (operation == "USE") scope.launch {
                    if (snack.showSnackbar("已扣减库存", "撤销", withDismissAction = true,
                            duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
                        val reversed = runCatching { model.dao.undo(eventId) }.getOrDefault(false)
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
private fun FabricDetails(fabric: Fabric, model: InventoryModel, edit: () -> Unit, adjust: () -> Unit, copy: () -> Unit,
                          source: Fabric?, openSource: () -> Unit,
                          history: () -> Unit, modifier: Modifier = Modifier, showName: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val scope = rememberCoroutineScope()
    var archiveMessage by rememberSaveable(fabric.id) { mutableStateOf<String?>(null) }
    var photo by rememberSaveable(fabric.id) { mutableStateOf<String?>(null) }
    var showMore by remember(fabric.id) { mutableStateOf(false) }
    var confirmArchive by rememberSaveable(fabric.id) { mutableStateOf(false) }
    var confirmTrash by rememberSaveable(fabric.id) { mutableStateOf(false) }
    var split by rememberSaveable(fabric.id) { mutableStateOf(false) }
    var archiving by remember(fabric.id) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (showName) Text(fabric.name, style = type.headlineSmall)
        val category = listOf(fabric.category, fabric.type).filter(String::isNotBlank).joinToString(" · ")
        if (category.isNotEmpty()) Text(category, style = type.bodyMedium, color = colors.onSurfaceVariant)
        Surface(color = colors.primaryContainer, contentColor = colors.onPrimaryContainer,
            shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val status = when {
                    fabric.trashed -> " · 废纸篓"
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
        if (!fabric.archived && !fabric.trashed) Button(onClick = adjust, modifier = Modifier.fillMaxWidth()) {
            Text(if (fabric.remaining == null) "补录余量" else "管理余量")
        }
        OutlinedButton(onClick = history, modifier = Modifier.fillMaxWidth()) { Text("使用记录") }
        val facts = listOf("型号或别名" to fabric.aliases,
            "结构化尺寸" to listOfNotNull(fabric.widthMm?.let { "宽 ${formatCm(it)} cm" },
                fabric.lengthMm?.let { "长 ${formatCm(it)} cm" }).joinToString(" · "),
            "尺寸说明" to fabric.dimensions, "标签" to fabric.tags,
            "低库存提醒" to fabric.lowStockAt?.let { "${fabric.measure.format(it)} ${fabric.measure.label}" }.orEmpty(),
            "备注" to fabric.notes).filter { it.second.isNotBlank() }
        if (facts.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            facts.forEach { (label, value) ->
                Column {
                    Text(label, style = type.labelMedium, color = colors.onSurfaceVariant)
                    Text(value, style = type.bodyMedium, color = colors.onSurface)
                }
            }
        }
        if (source != null) OutlinedButton(onClick = openSource) { Text("查看来源 · ${source.name}") }
        HorizontalDivider()
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (fabric.trashed) TextButton(onClick = { confirmTrash = true }, enabled = !archiving) { Text("恢复条目") }
            else {
                TextButton(onClick = edit) { Text("编辑资料") }
                Box {
                    TextButton(onClick = { showMore = true }, enabled = !archiving) { Text("更多操作") }
                    DropdownMenu(expanded = showMore, onDismissRequest = { showMore = false }) {
                        DropdownMenuItem(text = { Text("复制资料") }, onClick = { showMore = false; copy() })
                        DropdownMenuItem(text = { Text(if (fabric.archived) "移出归档" else "归档") },
                            onClick = { showMore = false; confirmArchive = true })
                        if (!fabric.archived && (fabric.remaining ?: 0L) > 0L)
                            DropdownMenuItem(text = { Text("拆分余料") }, onClick = { showMore = false; split = true })
                        DropdownMenuItem(text = { Text("移到废纸篓") }, onClick = { showMore = false; confirmTrash = true })
                    }
                }
            }
        }
        archiveMessage?.let { Text(it, color = colors.error) }
    }
    if (split) SplitFabricDialog(fabric, model) { split = false }
    if (confirmTrash) AlertDialog(
        onDismissRequest = { if (!archiving) confirmTrash = false },
        title = { Text(if (fabric.trashed) "恢复这块布料？" else "移到废纸篓？") },
        text = { Text(if (fabric.trashed) "条目会回到原来的库存或归档状态。" else "照片和历史会保留，可在「废纸篓」筛选中恢复。") },
        confirmButton = {
            Button(enabled = !archiving, onClick = {
                archiving = true
                scope.launch {
                    try {
                        check(model.dao.setTrashed(fabric.id, !fabric.trashed) == 1)
                        confirmTrash = false
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { archiveMessage = "操作失败，请重试"; confirmTrash = false }
                    finally { archiving = false }
                }
            }) { Text(if (fabric.trashed) "恢复" else "移到废纸篓") }
        }, dismissButton = { TextButton(enabled = !archiving, onClick = { confirmTrash = false }) { Text("取消") } })
    if (confirmArchive) {
        val target = !fabric.archived
        AlertDialog(onDismissRequest = { if (!archiving) confirmArchive = false },
            title = { Text(if (target) "归档这块布料？" else "移出归档？") },
            text = { Text(if (target) "照片、库存余量和流水会保留。你可以从「已归档」筛选中找回。"
                else "移出后可重新管理余量。") },
            confirmButton = { Button(enabled = !archiving, onClick = {
                archiving = true
                scope.launch {
                    try {
                        if (model.dao.setArchived(fabric.id, target) != 1) archiveMessage = "这条布料已不存在"
                        confirmArchive = false
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { archiveMessage = "更新归档状态失败"; confirmArchive = false }
                    finally { archiving = false }
                }
            }) { Text(if (target) "归档" else "移出归档") } },
            dismissButton = { TextButton(onClick = { confirmArchive = false }, enabled = !archiving) { Text("取消") } })
    }
    val photos = fabric.photoIds
    photo?.takeIf { it in photos }?.let { id ->
        val pager = rememberPagerState(initialPage = photos.indexOf(id), pageCount = { photos.size })
        val previewHeight = (LocalConfiguration.current.screenHeightDp / 2).coerceIn(100, 360).dp
        AlertDialog(onDismissRequest = { photo = null }, title = { Text("布料照片 ${pager.currentPage + 1} / ${photos.size}") },
            text = {
                Column {
                    HorizontalPager(pager, Modifier.fillMaxWidth().height(previewHeight)) { index ->
                        AsyncImage(model.photo(photos[index]), "布料大图 ${index + 1}", Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit)
                    }
                    if (photos.size > 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(enabled = pager.currentPage > 0, onClick = {
                            scope.launch { pager.animateScrollToPage((pager.currentPage - 1).coerceAtLeast(0)) }
                        }) { Text("上一张") }
                        TextButton(enabled = pager.currentPage < photos.lastIndex, onClick = {
                            scope.launch { pager.animateScrollToPage((pager.currentPage + 1).coerceAtMost(photos.lastIndex)) }
                        }) { Text("下一张") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { photo = null }) { Text("关闭") } })
    }
}


@Composable
private fun UsageHistoryDialog(fabric: Fabric, model: InventoryModel, entries: List<Fabric>,
                               openRelated: (Long) -> Unit, close: () -> Unit) {
    val history by remember(fabric.id, model) { model.dao.history(fabric.id) }.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    val formatter = remember { DateFormat.getDateTimeInstance() }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var undoing by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.48f).toInt().coerceIn(96, 440).dp
    val names = remember(entries) { entries.associate { it.id to it.name } }
    AlertDialog(onDismissRequest = { if (!undoing) close() }, title = { Text("使用记录") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(fabric.name, style = type.titleSmall, color = colors.onSurface)
                message?.let { Text(it, style = type.bodySmall) }
                val events = history
                when {
                    events == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    events.isEmpty() -> Text("暂无记录")
                    else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
                        items(events.size, key = { events[it].id }) { index ->
                            val event = events[index]
                            val amount = when (event.operation) {
                                "USE", "SPLIT" -> " −${fabric.measure.format(event.quantity)} ${fabric.measure.label}"
                                "ADD", "UNDO" -> " +${fabric.measure.format(event.quantity)} ${fabric.measure.label}"
                                else -> ""
                            }
                            Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(operationName(event.operation) + amount, style = type.titleSmall, color = colors.onSurface)
                                val balance = event.result?.let { "${fabric.measure.format(it)} ${fabric.measure.label}" } ?: "待测量"
                                Text("余量 $balance", style = type.bodySmall)
                                if (event.note.isNotBlank()) Text("用途 · ${event.note}", style = type.bodyMedium)
                                event.relatedId?.let { id -> names[id]?.let { name ->
                                    TextButton(enabled = !undoing, onClick = { openRelated(id) }) { Text("查看余料 · $name") }
                                } }
                                Text(formatter.format(Date(event.createdAt)), style = type.bodySmall, color = colors.onSurfaceVariant)
                                if (index == 0 && !fabric.archived && !fabric.trashed && event.operation == "USE") {
                                    TextButton(enabled = !undoing, onClick = {
                                        undoing = true
                                        scope.launch {
                                            try {
                                                message = if (model.dao.undo(event.id)) "已撤销" else "这次扣减已无法撤销"
                                            } catch (cancel: CancellationException) {
                                                throw cancel
                                            } catch (_: Exception) {
                                                message = "撤销失败，请重试"
                                            } finally {
                                                undoing = false
                                            }
                                        }
                                    }) { Text("撤销最近扣减") }
                                }
                            }
                            if (index < events.lastIndex) HorizontalDivider()
                        }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = close, enabled = !undoing) { Text("返回详情") } })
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
    var cm by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf(false) }
    val measure = fabric.measure
    val quantity = if (operation == "FINISH") 0L else measure.parse(input, cm)
    val available = fabric.remaining ?: 0L
    val result = quantity?.let { amount -> when (operation) {
        "USE" -> if (amount in 1L..available) available - amount else null
        "ADD" -> if (fabric.remaining != null && amount in 1L..(Long.MAX_VALUE - available)) available + amount else null
        else -> amount
    } }
    val scope = rememberCoroutineScope()
    val body: @Composable () -> Unit = {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("当前余量 ${fabric.balance}")
            val operations = listOf("USE", "ADD", "COUNT", "FINISH").filter {
                fabric.remaining != null || it == "COUNT" || it == "FINISH"
            }
            Choice("操作", operations.map(::operationName), operationName(operation)) { title ->
                operation = operations.first { operationName(it) == title }
                error = false
            }
            if (operation != "FINISH") {
                val quick = prefs.optString("quick-${measure.name}").split(',')
                    .filter { (measure.parse(it) ?: 0L) > 0 }.ifEmpty { measure.suggestions }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    quick.forEach { amount ->
                        FilterChip(selected = !cm && input == amount, onClick = { cm = false; input = amount; error = false },
                            label = { Text("$amount ${measure.label}") })
                    }
                }
                if (measure == Measure.METRE) FilterChip(cm, { cm = !cm; input = "" }, label = { Text("按厘米输入") })
                QuantityField(input, { input = it; error = false }, "用量（${if (cm) "厘米" else measure.label}）",
                    input.isNotBlank() && result == null)
            }
            if (result != null) Surface(color = MaterialTheme.colorScheme.primaryContainer,
                shape = catalogShape, modifier = Modifier.fillMaxWidth()) {
                Text("操作后余量 · ${measure.format(result)} ${measure.label}", Modifier.padding(12.dp),
                    style = MaterialTheme.typography.titleMedium)
            }
            if (operation == "USE") {
                if (showNote) OutlinedTextField(note, { note = it.take(500) }, Modifier.fillMaxWidth(),
                    label = { Text("用途或项目（选填）") }, minLines = 1, maxLines = 3)
                else TextButton(onClick = { showNote = true }) { Text("添加用途备注") }
            }
            if (input.isNotBlank() && result == null) Text("请输入有效数值，并核对计量精度和库存上限。")
            if (error) Text("库存更新失败，请检查当前余量后重试。", color = MaterialTheme.colorScheme.error)
        }
    }
    val confirm: @Composable () -> Unit = {
        Button(enabled = result != null && !busy, onClick = {
            busy = true
            val action = if (operation == "FINISH") "COUNT" else operation
            scope.launch {
                try {
                    val resultId = model.dao.adjust(fabric.id, requireNotNull(quantity), action, if (action == "USE") note else "")
                    if (resultId != null) saved(resultId, action) else error = true
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { error = true }
                finally { busy = false }
            }
        }) { Text(if (fabric.remaining == null && operation == "COUNT") "保存余量" else "确认${operationName(operation)}") }
    }
    val title = "管理余量 · ${fabric.name}"
    if (LocalConfiguration.current.screenWidthDp < 760) {
        ModalBottomSheet(onDismissRequest = { if (!busy) close() }) {
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Box(Modifier.weight(1f, fill = false).padding(vertical = 12.dp)) { body() }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    confirm()
                    TextButton(onClick = close, enabled = !busy) { Text("取消") }
                }
            }
        }
    } else AlertDialog(onDismissRequest = { if (!busy) close() },
        title = { Text(title) }, text = body, confirmButton = confirm,
        dismissButton = { TextButton(onClick = close, enabled = !busy) { Text("取消") } })
}

@Composable
internal fun Choice(label: String, options: List<String>, chosen: String, select: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text("$label · ${chosen.ifEmpty { "未选" }}") }
        DropdownMenu(open, { open = false }) {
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
    OutlinedTextField(value, change, modifier, label = { Text(label) }, singleLine = true, isError = error,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
}
