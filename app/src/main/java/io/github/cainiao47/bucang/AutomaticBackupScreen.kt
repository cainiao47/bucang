package io.github.cainiao47.bucang

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.*

@Composable
internal fun AutomaticBackupScreen(model: InventoryModel, target: BackupTarget, back: () -> Unit,
                                   restore: (PreparedBackup) -> Unit) {
    val context = LocalContext.current
    val manager = remember(context) { AutoBackups(context.applicationContext) }
    val saved = remember(manager, target) { manager.load(target) }
    val scope = rememberCoroutineScope()
    val local = target == BackupTarget.Local
    var frequency by rememberSaveable(target) { mutableStateOf(saved.frequency) }
    var keep by rememberSaveable(target) { mutableStateOf(saved.keep.toString()) }
    var folder by rememberSaveable(target) { mutableStateOf(saved.folder) }
    var busy by remember { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf(manager.status(target)) }
    var message by rememberSaveable { mutableStateOf("") }
    var copies by remember { mutableStateOf<List<BackupCopy>?>(null) }
    val options = AutoBackupOptions(frequency, keep.toIntOrNull() ?: 0, folder.trim())
    val resolved = if (local) manager.folderLabel(folder) else runCatching {
        manager.destination(model.dav.load(), options).root().toString()
    }.getOrDefault("请先在 WebDAV 连接设置中填写地址")
    val canSave = options.keep in 1..30 && (local || folder.split('/').none { it.trim() in setOf(".", "..") }) &&
        (local || frequency == BackupFrequency.Off || resolved.startsWith("https://"))
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.takePersistableUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            folder = uri.toString()
            message = ""
        }.onFailure { message = "无法持续访问该目录，请改选其他文件夹。" }
    }

    fun work(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = ""
        scope.launch {
            try { action() }
            catch (cancel: CancellationException) { throw cancel }
            catch (e: Exception) {
                message = e.message?.takeIf { it.startsWith("WebDAV 返回 HTTP") || it == "系统未接受备份计划" }
                    ?: "操作失败，请检查目录权限、连接与剩余空间。"
            } finally {
                status = manager.status(target)
                busy = false
            }
        }
    }

    BackHandler { if (!busy) back() }
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = { CatalogTopBar(if (local) "本地自动备份" else "WebDAV 自动备份", back, backEnabled = !busy) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CatalogFieldChoice("频率", BackupFrequency.entries.map(BackupFrequency::label), frequency.label) { label ->
                    frequency = BackupFrequency.entries.first { it.label == label }
                }
                QuantityField(keep, { keep = it.take(2) }, "最多保留份数（1–30）",
                    options.keep !in 1..30, Modifier.fillMaxWidth())
                Text("新增备份成功后，清理此设备在当前目录生成的旧自动备份。手动备份和其他设备的备份会保留。",
                    style = MaterialTheme.typography.bodyMedium)
                if (local) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !busy, onClick = { choose.launch(null) }) { Text("选择目录") }
                    TextButton(enabled = !busy && folder.isNotBlank(), onClick = { folder = "" }) { Text("用应用专用目录") }
                } else OutlinedTextField(folder, { folder = it }, Modifier.fillMaxWidth(),
                    label = { Text("自动备份目录（选填）") }, singleLine = true,
                    supportingText = { Text("留空沿用连接设置；填写时使用服务器上已存在的相对目录。") })
                Text("位置")
                Text(resolved, style = MaterialTheme.typography.bodyMedium)
                val frequencyHelp = when (frequency) {
                    BackupFrequency.OnOpen -> "打开或回到布仓时检查，按设备本地日期每天最多成功一次。"
                    BackupFrequency.Daily, BackupFrequency.Weekly -> "由 Android 执行定时任务，省电或网络条件可能推迟备份。"
                    BackupFrequency.Off -> null
                }
                frequencyHelp?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodyMedium)
                if (message.isNotBlank()) Text(message)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Button(enabled = canSave && !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                    work { manager.save(target, options); message = "计划已保存" }
                }) { Text("保存计划") }
                OutlinedButton(enabled = canSave && !busy && (local || resolved.startsWith("https://")),
                    modifier = Modifier.fillMaxWidth(), onClick = {
                        work { manager.save(target, options); manager.run(target, model) }
                    }) { Text("保存并立即备份") }
                TextButton(enabled = !busy, onClick = {
                    work {
                        copies = withContext(Dispatchers.IO) {
                            if (local) manager.localCopies(options.folder).filter { isAutomaticBackup(it.name) }
                            else model.dav.list(manager.destination(model.dav.load(), options))
                                .filter(::isAutomaticBackup).map { BackupCopy(it) }
                        }
                    }
                }) { Text("恢复此目录的自动备份") }
            }
        }
    }
    copies?.let { list ->
        AutomaticCopyPicker(list, dismiss = { copies = null }) { copy ->
            copies = null
            work {
                val prepared = withContext(Dispatchers.IO) {
                    if (local) manager.openLocal(copy).use { model.backup.read(it) }
                    else {
                        val file = File.createTempFile("restore-auto-", ".zip", context.cacheDir)
                        try {
                            model.dav.download(manager.destination(model.dav.load(), options), copy.name, file)
                            file.inputStream().use { model.backup.read(it) }
                        } finally { file.delete() }
                    }
                }
                restore(prepared)
            }
        }
    }
}

@Composable
internal fun AutomaticCopyPicker(copies: List<BackupCopy>, dismiss: () -> Unit, select: (BackupCopy) -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Text("选择自动备份") },
        text = {
            if (copies.isEmpty()) Text("目录里暂无自动备份。")
            else LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                items(copies) { copy ->
                    ListItem(headlineContent = { Text(automaticBackupLabel(copy.name)) },
                        supportingContent = { Text(copy.name) },
                        modifier = Modifier.clickable { select(copy) })
                }
            }
        }, confirmButton = { TextButton(onClick = dismiss) { Text("取消") } })
}
