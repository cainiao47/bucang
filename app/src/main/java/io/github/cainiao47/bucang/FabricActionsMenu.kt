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
        IconButton(onClick = { menu = true }, enabled = !busy) {
            Icon(Icons.Default.MoreVert, contentDescription = "更多操作 · ${fabric.name}")
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (fabric.trashed) {
                DropdownMenuItem(text = { Text("恢复条目") }, onClick = { menu = false; confirmation = "restore" })
            } else {
                DropdownMenuItem(text = { Text("编辑资料") }, onClick = { menu = false; edit() })
                if (!fabric.archived) {
                    DropdownMenuItem(text = { Text("管理余量") }, onClick = { menu = false; adjust() })
                    if ((fabric.remaining ?: 0L) > 0L)
                        DropdownMenuItem(text = { Text("拆分余料") }, onClick = { menu = false; split = true })
                }
                DropdownMenuItem(text = { Text("复制资料") }, onClick = { menu = false; copy() })
                DropdownMenuItem(text = { Text(if (fabric.archived) "移出归档" else "归档") },
                    onClick = { menu = false; confirmation = "archive" })
                DropdownMenuItem(text = { Text("移到废纸篓") }, onClick = { menu = false; confirmation = "trash" })
            }
            DropdownMenuItem(text = { Text("使用记录") }, onClick = { menu = false; history() })
        }
    }

    if (split) SplitFabricDialog(fabric, model) { split = false }
    if (failed) AlertDialog(onDismissRequest = { failed = false }, title = { Text("操作失败") },
        text = { Text("条目可能已更新，请刷新后重试。") },
        confirmButton = { TextButton(onClick = { failed = false }) { Text("关闭") } })
    confirmation?.let { action ->
        val label = when (action) {
            "restore" -> "恢复条目"
            "trash" -> "移到废纸篓"
            else -> if (fabric.archived) "移出归档" else "归档"
        }
        val description = when (action) {
            "restore" -> "条目将回到原来的库存或归档状态。"
            "trash" -> "照片和用布记录将保留，可在「废纸篓」筛选中恢复。"
            else -> if (fabric.archived) "移出后可重新管理余量。" else "照片、库存余量和流水将保留。"
        }
        AlertDialog(onDismissRequest = { if (!busy) confirmation = null },
            title = { Text("$label「${fabric.name}」？") }, text = { Text(description) },
            confirmButton = {
                Button(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            val updated = when (action) {
                                "restore" -> model.dao.setTrashed(fabric.id, false)
                                "trash" -> model.dao.setTrashed(fabric.id, true)
                                else -> model.dao.setArchived(fabric.id, !fabric.archived)
                            }
                            failed = updated != 1
                        } catch (cancel: CancellationException) { throw cancel }
                        catch (_: Exception) { failed = true }
                        finally { busy = false; confirmation = null }
                    }
                }) { Text(label) }
            }, dismissButton = { TextButton(enabled = !busy, onClick = { confirmation = null }) { Text("取消") } })
    }
}
