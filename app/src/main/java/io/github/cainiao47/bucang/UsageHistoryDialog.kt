package io.github.cainiao47.bucang

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private enum class HistoryEdit(val label: String) { Note("修改备注"), Photo("修改图片"), Quantity("修改数量") }

@Composable
internal fun UsageHistoryDialog(
    fabric: Fabric, model: InventoryModel, entries: List<Fabric>, openRelated: (Long) -> Unit, close: () -> Unit,
) {
    val history by remember(fabric.id, model) { model.dao.history(fabric.id) }.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    val formatter = remember { DateFormat.getDateTimeInstance() }
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.60f).toInt().coerceIn(110, 560).dp
    val names = remember(entries) { entries.associate { it.id to it.name } }
    var preview by rememberSaveable { mutableStateOf<String?>(null) }
    var editId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editType by rememberSaveable { mutableStateOf<HistoryEdit?>(null) }
    var undoId by rememberSaveable { mutableStateOf<Long?>(null) }
    var undoing by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    val events = history
    val reversed = remember(events) { events.orEmpty().mapNotNull(Usage::reverses).toSet() }
    val active = !fabric.archived && !fabric.trashed

    CatalogDialog(onDismissRequest = { if (!undoing) close() }, title = { Text("使用记录") },
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.padding(horizontal = 16.dp).widthIn(max = 640.dp).fillMaxWidth(),
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(fabric.name, style = MaterialTheme.typography.titleSmall)
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                when {
                    events == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    events.isEmpty() -> Text("暂无记录")
                    else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = maxHeight),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(events, key = Usage::id) { event ->
                            val canEditQuantity = active && event.id !in reversed
                            UsageHistoryCard(event, fabric, model, formatter.format(Date(event.createdAt)), event.id in reversed,
                                related = event.relatedId?.takeIf { it in names }?.let { id -> { openRelated(id) } },
                                photo = { preview = it },
                                edit = { kind -> editId = event.id; editType = kind; message = null },
                                undo = { undoId = event.id },
                                quantityEditable = canEditQuantity,
                                undoable = canEditQuantity && event.id == events.first().id)
                        }
                    }
                }
            }
        }, confirmButton = { TextButton(enabled = !undoing, onClick = close) { Text("关闭") } })

    editType?.let { kind ->
        val current = events?.firstOrNull { it.id == editId }
        if (current != null) key(current.id, kind) {
            val expected = remember { current }
            UsageEditDialog(expected, fabric, kind, model, close = { editId = null; editType = null },
                saved = { message = "已更新记录"; editId = null; editType = null })
        }
    }
    undoId?.let { id ->
        val latest = events?.firstOrNull { it.id == id }
        if (latest != null) key(id) {
            val expected = remember { latest }
            fun dismiss() { if (!undoing) undoId = null }
            CatalogDialog(onDismissRequest = ::dismiss, title = { Text("撤销这次用布？") },
                text = { Text("将把 ${fabric.measure.format(expected.quantity)} ${fabric.measure.quantityLabel} 加回库存，并保留一条撤销记录。") },
                confirmButton = {
                    CatalogPrimaryButton(enabled = !undoing, onClick = {
                        undoing = true
                        scope.launch {
                            try { message = if (model.dao.undo(id, expected)) "已撤销" else "记录或库存已变化，无法撤销" }
                            catch (cancel: CancellationException) { throw cancel }
                            catch (_: Exception) { message = "撤销失败，请重试" }
                            finally { undoing = false; undoId = null }
                        }
                    }) { Text("确认撤销") }
                }, dismissButton = { TextButton(enabled = !undoing, onClick = ::dismiss) { Text("取消") } })
        }
    }
    preview?.let { id ->
        Dialog(onDismissRequest = { preview = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.88f))
                .clickable(onClickLabel = "关闭照片预览") { preview = null }, contentAlignment = Alignment.Center) {
                AsyncImage(model.photo(id), contentDescription = "用布照片", contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(12.dp))
            }
        }
    }
}

@Composable
private fun UsageHistoryCard(
    event: Usage, fabric: Fabric, model: InventoryModel, date: String, reversed: Boolean,
    related: (() -> Unit)?, photo: (String) -> Unit, edit: (HistoryEdit) -> Unit, undo: () -> Unit,
    quantityEditable: Boolean, undoable: Boolean,
) {
    var menu by remember { mutableStateOf(false) }
    val canEdit = event.operation == "USE" && !fabric.trashed
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val amount = fabric.measure.format(event.quantity)
    val displayAmount = when (event.operation) {
        "USE", "SPLIT" -> " −$amount ${fabric.measure.quantityLabel}"
        "ADD", "UNDO" -> " +$amount ${fabric.measure.quantityLabel}"
        else -> ""
    }
    val balance = event.result?.let { "${fabric.measure.format(it)} ${fabric.measure.quantityLabel}" } ?: "待测量"
    Surface(shape = catalogCardShape, color = colors.catalogPanelColor,
        modifier = Modifier.fillMaxWidth().catalogRowRelief(catalogCardShape)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(operationName(event.operation) + displayAmount + if (reversed) " · 已撤销" else "",
                    style = type.titleSmall)
                Text("余量 $balance", style = type.bodySmall)
                if (event.note.isNotBlank()) Text(event.note, style = type.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(date, style = type.bodySmall, color = colors.onSurfaceVariant)
                if (related != null) TextButton(onClick = related) { Text("查看余料") }
            }
            event.photoId?.let { id ->
                AsyncImage(model.photo(id), "查看用布照片", Modifier.size(50.dp).clip(catalogShape).clickable { photo(id) },
                    contentScale = ContentScale.Crop)
            }
            if (canEdit) {
                if (event.photoId != null) {
                    val stitch = colors.outline.copy(alpha = 0.62f)
                    Box(Modifier.width(1.dp).height(38.dp).drawBehind {
                        drawLine(stitch, Offset(center.x, 0f), Offset(center.x, size.height), strokeWidth = 0.7.dp.toPx(),
                            cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())))
                    })
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "记录操作 · $date") }
                    CatalogMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        HistoryEdit.entries.forEach { kind ->
                            if (kind != HistoryEdit.Quantity || quantityEditable)
                                DropdownMenuItem(text = { Text(kind.label) }, onClick = { menu = false; edit(kind) })
                        }
                        if (undoable) {
                            HorizontalDivider()
                            DropdownMenuItem(text = { Text("撤销这次用布", color = colors.error) },
                                onClick = { menu = false; undo() })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageEditDialog(
    expected: Usage, fabric: Fabric, kind: HistoryEdit, model: InventoryModel, close: () -> Unit, saved: () -> Unit,
) {
    var note by rememberSaveable { mutableStateOf(expected.note) }
    var amount by rememberSaveable { mutableStateOf(fabric.measure.format(expected.quantity)) }
    var draft by rememberSaveable { mutableStateOf<String?>(null) }
    var removePhoto by rememberSaveable { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val quantity = if (kind == HistoryEdit.Quantity) fabric.measure.parse(amount)?.takeIf { it > 0 } else expected.quantity
    val scope = rememberCoroutineScope()
    fun discard() {
        if (busy || importing) return
        draft?.let { model.usageDraft(it).delete() }
        close()
    }

    CatalogDialog(onDismissRequest = ::discard, title = { Text(kind.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (kind) {
                    HistoryEdit.Note -> CatalogInput(note, { note = it.take(500); error = null },
                        label = { Text("用途或项目（选填）") }, minLines = 2, maxLines = 5, enabled = !busy)
                    HistoryEdit.Photo -> UsagePhotoField(model, draft, expected.photoId.takeUnless { removePhoto }, !busy,
                        busy = { importing = it }, changed = { draft = it; removePhoto = false; error = null },
                        remove = {
                            draft?.let { model.usageDraft(it).delete() }
                            draft = null
                            removePhoto = true
                            error = null
                        })
                    HistoryEdit.Quantity -> {
                        QuantityField(amount, { amount = it; error = null }, "用布数量（${fabric.measure.quantityLabel}）",
                            amount.isNotBlank() && quantity == null, Modifier.fillMaxWidth())
                        Text("保存后会重新计算本条及后续记录的余量。后续实盘数量仍按盘点记录计算。")
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            CatalogPrimaryButton(enabled = !busy && !importing && quantity != null, onClick = {
                val valid = quantity ?: return@CatalogPrimaryButton
                busy = true
                error = null
                scope.launch {
                    try {
                        when (model.editUsageWithPhoto(expected, valid, note, draft, removePhoto)) {
                            UsageEditResult.Saved -> { draft = null; saved() }
                            UsageEditResult.Unavailable -> error = "记录已变化或不能修改，请关闭后重新打开。"
                            UsageEditResult.InvalidBalance -> error = "改动后会有库存不足或历史余量无法核对，请检查数量。"
                        }
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { error = "保存失败，请重试。" }
                    finally { busy = false }
                }
            }) { Text("保存修改") }
        }, dismissButton = { TextButton(enabled = !busy && !importing, onClick = ::discard) { Text("取消") } })
}
