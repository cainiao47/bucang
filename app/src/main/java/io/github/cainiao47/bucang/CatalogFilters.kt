package io.github.cainiao47.bucang

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import java.text.Collator
import org.json.JSONObject

internal data class CatalogFilters(
    val category: String = "全部",
    val storage: String = "全部",
    val status: String = "在库与待测量",
    val unit: String = "全部",
    val tag: String = "",
    val width: String = "",
    val length: String = "",
    val order: String = "最新录入",
    val origin: String = "全部",
    val type: String = "全部",
) {
    val dimensionsValid get() = (width.isBlank() || centimetres(width) != null) &&
        (length.isBlank() || centimetres(length) != null)

    fun matching(entries: List<Fabric>, query: String, nameOrder: Collator, sorted: Boolean = true): List<Fabric> {
        if (!dimensionsValid) return emptyList()
        val terms = query.trim().split(Regex("\\s+")).filter(String::isNotBlank)
        val minW = centimetres(width)
        val minL = centimetres(length)
        val matches = entries.filter { fabric ->
            val balanceMatches = when (status) {
                "已归档" -> fabric.archived
                "已用完" -> !fabric.archived && fabric.remaining == 0L
                "待测量" -> !fabric.archived && fabric.remaining == null
                "低库存" -> !fabric.archived && fabric.isLowStock
                "全部未归档" -> !fabric.archived
                else -> !fabric.archived && fabric.remaining != 0L
            }
            !fabric.trashed && balanceMatches && fabric.fitsDimensions(minW, minL) &&
                (tag.isBlank() || fabric.tags.split('、').any { it.equals(tag, true) }) &&
                (category == "全部" || fabric.category == category) &&
                (origin == "全部" || fabric.origin == origin) && (type == "全部" || fabric.type == type) &&
                (storage == "全部" || fabric.location == storage) &&
                (unit == "全部" || fabric.measure.label == unit) &&
                terms.all { term ->
                    listOf(fabric.name, fabric.origin, fabric.category, fabric.type, fabric.location, fabric.aliases, fabric.notes,
                        fabric.tags, fabric.dimensions).any { it.contains(term, ignoreCase = true) }
                }
        }
        if (!sorted) return matches
        return when (order) {
            "名称" -> matches.sortedWith { left, right -> nameOrder.compare(left.name, right.name) }
            "低库存优先" -> matches.sortedByDescending(Fabric::isLowStock)
            else -> matches
        }
    }

    fun removable(): List<Pair<String, CatalogFilters>> = listOfNotNull(
        if (origin != "全部") "来源 · $origin" to copy(origin = "全部", type = "全部") else null,
        if (category != "全部") "分类 · $category" to copy(category = "全部", type = "全部") else null,
        if (type != "全部") "类型 · $type" to copy(type = "全部") else null,
        if (storage != "全部") "位置 · $storage" to copy(storage = "全部") else null,
        if (status != "在库与待测量") status to copy(status = "在库与待测量") else null,
        if (unit != "全部") "单位 · $unit" to copy(unit = "全部") else null,
        if (order != "最新录入") order to copy(order = "最新录入") else null,
        if (tag.isNotBlank()) "标签 · $tag" to copy(tag = "") else null,
        if (width.isNotBlank()) "宽 ≥ $width cm" to copy(width = "") else null,
        if (length.isNotBlank()) "长 ≥ $length cm" to copy(length = "") else null,
    )

    companion object {
        val Saver = listSaver<CatalogFilters, String>(
            save = { listOf(it.category, it.storage, it.status, it.unit, it.tag, it.width, it.length, it.order, it.origin, it.type) },
            restore = { CatalogFilters(it[0], it[1], it[2].takeUnless { status -> status == "废纸篓" } ?: "在库与待测量",
                it[3], it[4], it[5], it[6], it[7],
                it.getOrElse(8) { "全部" }, it.getOrElse(9) { "全部" }) },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CatalogFilterPanel(applied: CatalogFilters, entries: List<Fabric>, query: String, nameOrder: Collator,
                                wide: Boolean, motion: Boolean, prefs: JSONObject, close: () -> Unit, apply: (CatalogFilters) -> Unit) {
    var draft by rememberSaveable(stateSaver = CatalogFilters.Saver) { mutableStateOf(applied) }
    val count = remember(entries, query, nameOrder, draft) { draft.matching(entries, query, nameOrder, sorted = false).size }
    val locations = remember(entries) { entries.map(Fabric::location).filter(String::isNotBlank).distinct().sorted() }
    val tags = remember(entries) { entries.flatMap { it.tags.split('、') }.filter(String::isNotBlank).distinct().sorted() }
    val origins = fabricOrigins.filter { draft.origin == "全部" || draft.origin == it }
    val categories = (prefs.categories() + entries.map(Fabric::category)).distinct()
    val groups = categories.filter { draft.category == "全部" || draft.category == it }
    val typeOptions = (origins.flatMap { origin -> groups.flatMap { prefs.types(origin, it) } } +
        entries.filter { it.origin in origins && it.category in groups }.map(Fabric::type))
        .filter(String::isNotBlank).distinct()
    val colors = MaterialTheme.colorScheme
    val body: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("筛选布料", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = close) { Text("关闭") }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CatalogFieldChoice("来源", listOf("全部") + fabricOrigins, draft.origin) {
                    if (it != draft.origin) draft = draft.copy(origin = it, type = "全部")
                }
                CatalogFieldChoice("分类", listOf("全部") + categories, draft.category) {
                    if (it != draft.category) draft = draft.copy(category = it, type = "全部")
                }
                CatalogFieldChoice("类型", (listOf("全部") + typeOptions + draft.type).distinct(), draft.type) {
                    draft = draft.copy(type = it)
                }
                CatalogFieldChoice("位置", listOf("全部") + locations, draft.storage) { draft = draft.copy(storage = it) }
                CatalogFieldChoice("状态", listOf("在库与待测量", "低库存", "已用完", "待测量", "全部未归档", "已归档"),
                    draft.status) { draft = draft.copy(status = it) }
                if (tags.isNotEmpty()) CatalogFieldChoice("标签", listOf("") + tags, draft.tag) { draft = draft.copy(tag = it) }
                CatalogFieldChoice("单位", listOf("全部") + Measure.entries.map(Measure::label), draft.unit) { draft = draft.copy(unit = it) }
                CatalogFieldChoice("排序", listOf("最新录入", "名称", "低库存优先"), draft.order) { draft = draft.copy(order = it) }
                Text("最小尺寸", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleSmall)
                QuantityField(draft.width, { draft = draft.copy(width = it) }, "最小宽度（厘米）",
                    draft.width.isNotBlank() && centimetres(draft.width) == null, Modifier.fillMaxWidth())
                QuantityField(draft.length, { draft = draft.copy(length = it) }, "最小长度（厘米）",
                    draft.length.isNotBlank() && centimetres(draft.length) == null, Modifier.fillMaxWidth())
                if (!draft.dimensionsValid) Text("请填写大于 0 的厘米数。", color = colors.error)
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { draft = CatalogFilters() }) { Text("重置") }
                Button(onClick = { apply(draft) }, enabled = draft.dimensionsValid, modifier = Modifier.weight(1f)) {
                    Text(if (draft.dimensionsValid) "查看 $count 项" else "查看结果")
                }
            }
        }
    }
    if (!wide && motion) {
        ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colors.surface, scrimColor = colors.scrim.copy(alpha = 0.40f),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(0.88f).imePadding()) { body() }
        }
    } else {
        Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
            SideEffect {
                dialogWindow?.setDimAmount(0f)
                if (!motion) dialogWindow?.setWindowAnimations(0)
            }
            BackHandler(onBack = close)
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.matchParentSize().background(colors.scrim.copy(alpha = 0.40f))
                    .clickable(interactionSource = null, indication = null, onClickLabel = "关闭筛选", onClick = close))
                Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                    val align = if (wide) Alignment.CenterEnd else Alignment.BottomCenter
                    val panel: @Composable (Modifier) -> Unit = { modifier ->
                        Surface(modifier, shape = if (wide) RoundedCornerShape(24.dp)
                            else RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                            color = colors.surface, shadowElevation = 12.dp) { body() }
                    }
                    if (wide && motion) {
                        val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
                        AnimatedVisibility(visibleState = remember { MutableTransitionState(false).apply { targetState = true } },
                            modifier = Modifier.align(align), enter = slideInHorizontally(tween(220)) { it * direction / 4 }) {
                            panel(Modifier.padding(14.dp).widthIn(max = 420.dp).fillMaxWidth().fillMaxHeight())
                        }
                    } else {
                        val size = if (wide) Modifier.padding(14.dp).widthIn(max = 420.dp).fillMaxWidth().fillMaxHeight()
                            else Modifier.fillMaxWidth().fillMaxHeight(0.88f)
                        panel(Modifier.align(align).then(size))
                    }
                }
            }
        }
    }
}
