package io.github.cainiao47.bucang

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecycleBinScreen(model: InventoryModel, entries: List<Fabric>, close: () -> Unit) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var historyId by rememberSaveable { mutableStateOf<Long?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val colors = MaterialTheme.colorScheme
    val selected = entries.firstOrNull { it.id == selectedId }
    val history = entries.firstOrNull { it.id == historyId }

    fun run(task: suspend () -> String) {
        if (busy) return
        busy = true
        scope.launch {
            val result = try { task() }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { "操作失败，请重试" }
            finally { busy = false }
            snackbar.showSnackbar(result)
        }
    }
    BackHandler { if (!busy) close() }
    Scaffold(containerColor = colors.background,
        topBar = {
            TopAppBar(title = { Text("回收站") }, navigationIcon = {
                IconButton(enabled = !busy, onClick = close) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回库存")
                }
            }, actions = {
                TextButton(enabled = entries.isNotEmpty() && !busy, onClick = { confirmClear = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error)) { Text("一键清空") }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background))
        }, snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            if (entries.isEmpty()) Column(Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(36.dp),
                    tint = colors.onSurfaceVariant)
                Text("回收站为空", style = MaterialTheme.typography.titleMedium)
                Text("移到回收站的布料会出现在这里。", color = colors.onSurfaceVariant)
            } else LazyColumn(Modifier.widthIn(max = 700.dp).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text("${entries.size} 项 · 恢复后回到原来的库存或归档状态",
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                items(entries, key = Fabric::id) { entry ->
                    Surface(onClick = { selectedId = entry.id }, enabled = !busy, shape = catalogCardShape,
                        color = colors.catalogPanelColor, modifier = Modifier.fillMaxWidth().catalogRowRelief(catalogCardShape)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            entry.photoIds.firstOrNull()?.let { id ->
                                FabricImage(model, id, "布料封面", Modifier.size(52.dp).clip(catalogShape))
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(entry.name, style = MaterialTheme.typography.titleMedium)
                                Text(listOf(entry.balance, entry.location).filter(String::isNotBlank).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                            TextButton(enabled = !busy, onClick = {
                                run {
                                    check(model.dao.setTrashed(entry.id, false) == 1)
                                    "已恢复「${entry.name}」"
                                }
                            }) { Text("恢复") }
                        }
                    }
                }
            }
        }
    }
    if (confirmClear) CatalogDialog(onDismissRequest = { confirmClear = false },
        title = { Text("清空回收站？") },
        text = { Text("回收站中的 ${entries.size} 个布料条目及其用布记录将永久删除。此操作无法撤销。") },
        confirmButton = {
            CatalogPrimaryButton(enabled = entries.isNotEmpty() && !busy, onClick = {
                confirmClear = false
                selectedId = null
                historyId = null
                run { "已清空 ${model.backup.emptyRecycleBin()} 项" }
            }, colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError)) {
                Text("确认清空")
            }
        }, dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } })

    if (selected != null && history == null) CatalogDialog(onDismissRequest = { selectedId = null },
        title = { Text(selected.name) },
        text = {
            FabricDetails(selected, model, adjust = {}, source = null, openSource = {}, history = { historyId = selected.id })
        },
        confirmButton = { TextButton(onClick = { selectedId = null }) { Text("关闭") } })
    if (history != null) key(history.id) {
        UsageHistoryDialog(history, model, entries, openRelated = { selectedId = it; historyId = null }) { historyId = null }
    }
}
