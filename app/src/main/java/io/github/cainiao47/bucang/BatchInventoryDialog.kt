package io.github.cainiao47.bucang

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun BatchInventoryDialog(
    model: InventoryModel,
    selection: List<Fabric>,
    knownLocations: List<String>,
    dismiss: () -> Unit,
    completed: (Int) -> Unit,
) {
    val allArchived = selection.isNotEmpty() && selection.all(Fabric::archived)
    val archiveAction = if (allArchived) "移出归档" else "归档"
    var action by rememberSaveable { mutableStateOf("移动位置") }
    var location by rememberSaveable { mutableStateOf("") }
    var clearLocation by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val locations = remember(knownLocations) { knownLocations.filter(String::isNotBlank).distinct().sorted() }
    val archive = action != "移动位置"
    val targetLocation = if (clearLocation) "" else location.trim()
    val changed = when {
        archive -> selection.count { it.archived == allArchived }
        clearLocation || targetLocation.isNotEmpty() -> selection.count { it.location != targetLocation }
        else -> 0
    }

    AlertDialog(
        onDismissRequest = { if (!busy) dismiss() },
        title = { Text("批量操作 · ${selection.size} 项") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("操作", listOf("移动位置", archiveAction), if (archive) archiveAction else action) {
                    if (!busy) { action = it; error = false }
                }
                if (!archive) {
                    OutlinedTextField(location, { location = it; error = false }, Modifier.fillMaxWidth(),
                        label = { Text("新存放位置") }, enabled = !busy && !clearLocation, singleLine = true)
                    if (locations.isNotEmpty() && !clearLocation && !busy) {
                        Choice("常用位置", locations, location) { location = it; error = false }
                    }
                    TextButton(enabled = !busy, onClick = { clearLocation = !clearLocation; error = false }) {
                        Text(if (clearLocation) "将清空选中条目的位置 · 取消" else "清空存放位置")
                    }
                } else {
                    Text(if (allArchived) "移出归档后可重新管理余量。" else "归档的条目可从已归档筛选中找回。")
                }
                if (changed > 0) Text("将更新 $changed 项，库存数量、照片和流水会保留。")
                if (error) Text("批量更新失败，可以重试。", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = dismiss, enabled = !busy) { Text("取消") } },
        confirmButton = {
            Button(enabled = changed > 0 && !busy, onClick = {
                val ids = selection.map(Fabric::id)
                busy = true
                error = false
                scope.launch {
                    try {
                        val count = if (archive) model.dao.archiveBatch(ids, !allArchived)
                            else model.dao.moveBatch(ids, targetLocation)
                        completed(count)
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { error = true }
                    finally { busy = false }
                }
            }) { Text(if (busy) "正在更新" else "确认") }
        },
    )
}
