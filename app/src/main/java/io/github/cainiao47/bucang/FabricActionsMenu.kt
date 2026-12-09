package io.github.cainiao47.bucang

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun FabricActionsMenu(
    fabric: Fabric, model: InventoryModel, edit: () -> Unit, adjust: () -> Unit, copy: () -> Unit, history: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var confirmation by rememberSaveable(fabric.id) { mutableStateOf<String?>(null) }
    var split by rememberSaveable(fabric.id) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by rememberSaveable(fabric.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Box {
        val label = "更多操作 · ${fabric.name}"
        if (LocalCatalogDesign.current == CatalogDesign.Soft && !busy)
            SoftCatalogIconButton(LocalCatalogMotion.current, onClick = { menu = true }) { Icon(Icons.Default.MoreVert, label) }
        else IconButton(onClick = { menu = true }, enabled = !busy) { Icon(Icons.Default.MoreVert, label) }
        CatalogMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("编辑资料") }, onClick = { menu = false; edit() })
            DropdownMenuItem(text = { Text("管理余量") }, enabled = !fabric.archived,
                onClick = { menu = false; adjust() })
            DropdownMenuItem(text = { Text("使用记录") }, onClick = { menu = false; history() })
            if (!fabric.archived && (fabric.remaining ?: 0L) > 0L)
                DropdownMenuItem(text = { Text("拆分余料") }, onClick = { menu = false; split = true })
            DropdownMenuItem(text = { Text("复制资料") }, onClick = { menu = false; copy() })
            DropdownMenuItem(text = { Text(if (fabric.archived) "移出归档" else "归档") },
                onClick = { menu = false; confirmation = "archive" })
            HorizontalDivider()
            DropdownMenuItem(text = { Text("移到回收站", color = MaterialTheme.colorScheme.error) },
                onClick = { menu = false; confirmation = "trash" })
        }
    }

    if (split) SplitFabricDialog(fabric, model) { split = false }
    if (failed) CatalogDialog(onDismissRequest = { failed = false }, title = { Text("操作失败") },
        text = { Text("条目可能已更新，请刷新后重试。") },
        confirmButton = { TextButton(onClick = { failed = false }) { Text("关闭") } })
    confirmation?.let { action ->
        val label = when (action) {
            "trash" -> "移到回收站"
            else -> if (fabric.archived) "移出归档" else "归档"
        }
        val description = when (action) {
            "trash" -> "条目会从库存中隐藏。照片和用布记录会保留，可从首页右上角的回收站恢复。"
            else -> if (fabric.archived) "移出后可重新管理余量。" else "照片、库存余量和流水将保留。"
        }
        CatalogDialog(onDismissRequest = { if (!busy) confirmation = null },
            title = { Text("$label「${fabric.name}」？") }, text = { Text(description) },
            confirmButton = {
                CatalogPrimaryButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            val updated = if (action == "trash") model.dao.setTrashed(fabric.id, true)
                                else model.dao.setArchived(fabric.id, !fabric.archived)
                            failed = updated != 1
                        } catch (cancel: CancellationException) { throw cancel }
                        catch (_: Exception) { failed = true }
                        finally { busy = false; confirmation = null }
                    }
                }, colors = if (action == "trash") ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)
                    else ButtonDefaults.buttonColors()) { Text(label) }
            }, dismissButton = { TextButton(enabled = !busy, onClick = { confirmation = null }) { Text("取消") } })
    }
}
