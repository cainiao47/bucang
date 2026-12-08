package io.github.cainiao47.bucang

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun SettingsScreen(model: InventoryModel, prefs: JSONObject, entries: List<Fabric>, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf("") }
    var pending by remember { mutableStateOf<PreparedBackup?>(null) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    var showDav by rememberSaveable { mutableStateOf(false) }
    var remote by remember { mutableStateOf<List<String>?>(null) }
    var recent by remember { mutableStateOf(model.prefs().optLong("last-backup")) }
    var about by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberScrollState()

    BackHandler(enabled = busy) { }

    DisposableEffect(pending) {
        val preview = pending
        onDispose { preview?.close() }
    }

    fun work(task: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = ""
        scope.launch {
            try { task() }
            catch (cancel: CancellationException) { throw cancel }
            catch (e: Exception) {
                message = e.message?.takeIf { it.startsWith("WebDAV 返回 HTTP") || it in setOf(
                    "备份格式版本不受支持", "照片校验失败", "库存中有缺失照片", "无法保存恢复前备份",
                    "请输入不带账户或查询参数的 HTTPS 地址") }
                    ?: "操作失败。请检查文件、存储空间或 WebDAV 配置后重试。"
            } finally { busy = false }
        }
    }

    fun noteBackup() {
        recent = System.currentTimeMillis()
        model.preference("last-backup", recent)
    }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) work {
            withContext(Dispatchers.IO) {
                val temp = File.createTempFile("export-", ".zip", context.cacheDir)
                try {
                    temp.outputStream().use { model.backup.write(it) }
                    val out = requireNotNull(context.contentResolver.openOutputStream(uri))
                    out.use { target -> temp.inputStream().use { source -> source.copyTo(target) } }
                } finally { temp.delete() }
            }
            noteBackup()
            message = "备份已导出"
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work {
            pending = withContext(Dispatchers.IO) {
                requireNotNull(context.contentResolver.openInputStream(uri)).use { model.backup.read(it) }
            }
        }
    }

    if (about) {
        AboutScreen { about = false }
        return
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = { CatalogTopBar("设置", back, backEnabled = !busy) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(scroll),
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 660.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SettingsSection("外观") {
                    Choice("配色", listOf("冷灰靛蓝", "暖灰橄榄绿"), prefs.optString("palette", "冷灰靛蓝")) {
                        model.preference("palette", it)
                    }
                    Choice("深浅模式", listOf("跟随系统", "浅色", "深色"), prefs.optString("mode", "跟随系统")) {
                        model.preference("mode", it)
                    }
                    val motion = prefs.optBoolean("motion", true)
                    Row(Modifier.fillMaxWidth().toggleable(value = motion, role = Role.Switch,
                        onValueChange = { model.preference("motion", it) }),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("界面动效", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = motion, onCheckedChange = null)
                    }
                }
                SettingsSection("库存偏好") {
                    Choice("默认计量单位", Measure.entries.map(Measure::label),
                        Measure.valueOf(prefs.defaultMeasure()).label) { label ->
                        model.preference("default-unit", Measure.entries.first { it.label == label }.name)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { editor = "locations" }) { Text("管理存放位置") }
                        for (category in fabricTypes.keys) {
                            OutlinedButton(onClick = { editor = "types-$category" }) { Text("${category}类型") }
                        }
                    }
                    for (measure in Measure.entries) key(measure) {
                        var quick by rememberSaveable { mutableStateOf(prefs.optString("quick-${measure.name}", measure.suggestions.joinToString(","))) }
                        val valid = quick.isBlank() || quick.split(',', '，').all { (measure.parse(it) ?: 0) > 0 }
                        OutlinedTextField(quick, { quick = it }, Modifier.fillMaxWidth(),
                            label = { Text("${measure.label}快捷用量（逗号分隔）") }, isError = !valid,
                            trailingIcon = { TextButton(enabled = valid, onClick = {
                                quick = quick.replace('，', ',')
                                model.preference("quick-${measure.name}", quick)
                            }) { Text("保存") } }, singleLine = true)
                    }
                }
                SettingsSection("备份与恢复") {
                    if (recent > 0) Text("最近备份 ${DateFormat.getDateTimeInstance().format(Date(recent))}")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = !busy, onClick = { export.launch("布仓备份_${timestamp()}.zip") }) { Text("导出 ZIP") }
                        OutlinedButton(enabled = !busy, onClick = { import.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed")) }) { Text("导入 ZIP") }
                        OutlinedButton(enabled = !busy && File(context.filesDir, "before-restore.zip").isFile, onClick = {
                            work {
                                pending = withContext(Dispatchers.IO) {
                                    File(context.filesDir, "before-restore.zip").inputStream().use { model.backup.read(it) }
                                }
                            }
                        }) { Text("恢复上次导入前库存") }
                    }
                }
                SettingsSection("WebDAV") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = !busy, onClick = { showDav = true }) { Text("连接设置") }
                        OutlinedButton(enabled = !busy, onClick = {
                            work {
                                val files = model.dav.list(model.dav.load())
                                message = "连接成功，可用备份 ${files.size} 份"
                            }
                        }) { Text("测试连接") }
                        Button(enabled = !busy, onClick = {
                            work {
                                withTemp(context) { file ->
                                    withContext(Dispatchers.IO) { file.outputStream().use { model.backup.write(it) } }
                                    val suffix = UUID.randomUUID().toString().take(8)
                                    model.dav.upload(model.dav.load(), "bucang-${timestamp()}-$suffix.zip", file)
                                }
                                noteBackup()
                                message = "已上传 WebDAV 备份"
                            }
                        }) { Text("立即备份") }
                        OutlinedButton(enabled = !busy, onClick = {
                            work { remote = model.dav.list(model.dav.load()) }
                        }) { Text("查看历史") }
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (message.isNotEmpty()) Surface(shape = catalogShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Text(message, Modifier.fillMaxWidth().padding(14.dp))
                }
                OutlinedCard(onClick = { about = true }, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                    shape = catalogShape) {
                    ListItem(headlineContent = { Text("关于应用") },
                        supportingContent = { Text("布仓 ${BuildConfig.VERSION_NAME}") },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) })
                }
            }
        }
    }

    editor?.let { key ->
        val options = if (key == "locations") (prefs.values(key) + entries.map(Fabric::location))
            .filter(String::isNotBlank).distinct().sorted() else prefs.types(key.removePrefix("types-"))
        CatalogDialog(key, options, dismiss = { editor = null }, apply = { previous, replacement ->
            work {
                if (previous.isNotBlank() && replacement.isNotBlank()) {
                    if (key == "locations") model.dao.renameLocation(previous, replacement)
                    else model.dao.renameType(key.removePrefix("types-"), previous, replacement)
                }
                val next = (options.filterNot { it == previous } + replacement).filter(String::isNotBlank).distinct()
                model.preference(key, JSONArray(next))
                editor = null
            }
        })
    }
    if (showDav) {
        ConnectionDialog(model.dav, dismiss = { showDav = false }) {
            work {
                withContext(Dispatchers.IO) { model.dav.save(it) }
                showDav = false
                message = "连接设置已保存"
            }
        }
    }
    remote?.let { items ->
        AlertDialog(onDismissRequest = { remote = null }, title = { Text("WebDAV 历史备份") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (items.isEmpty()) Text("远端目录没有布仓备份。")
                    items.forEach { name ->
                        TextButton(onClick = {
                            remote = null
                            work {
                                withTemp(context) { file ->
                                    model.dav.download(model.dav.load(), name, file)
                                    pending = withContext(Dispatchers.IO) {
                                        file.inputStream().use { model.backup.read(it) }
                                    }
                                }
                            }
                        }) { Text(name) }
                    }
                }
            }, confirmButton = { TextButton(onClick = { remote = null }) { Text("关闭") } })
    }
    pending?.let { data ->
        AlertDialog(onDismissRequest = { if (!busy) pending = null }, title = { Text("恢复备份") },
            text = { Text("备份时间 ${DateFormat.getDateTimeInstance().format(Date(data.created))}\n" +
                "${data.fabrics.size} 条布料、${data.photoCount} 张照片\n\n" +
                "恢复会替换当前库存和偏好。布仓会先保留当前数据的恢复前备份。") },
            confirmButton = {
                Button(enabled = !busy, onClick = {
                    work {
                        model.backup.apply(data)
                        recent = model.prefs().optLong("last-backup")
                        pending = null
                        message = "库存已恢复"
                    }
                }) { Text("确认恢复") }
            }, dismissButton = { TextButton(onClick = { pending = null }, enabled = !busy) { Text("取消") } })
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), shape = catalogShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            HorizontalDivider()
            content()
        }
    }
}

private fun timestamp(): String = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())

private suspend fun <T> withTemp(context: Context, body: suspend (File) -> T): T {
    val file = withContext(Dispatchers.IO) { File.createTempFile("dav-", ".zip", context.cacheDir) }
    return try { body(file) } finally { file.delete() }
}

@Composable
private fun CatalogDialog(key: String, options: List<String>, dismiss: () -> Unit,
                          apply: (String, String) -> Unit) {
    var previous by rememberSaveable(key) { mutableStateOf("") }
    var replacement by rememberSaveable(key) { mutableStateOf("") }
    val title = if (key == "locations") "管理存放位置" else "管理${key.removePrefix("types-")}类型"
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) }, text = {
        Column {
            Choice("要修改的名称", listOf("") + options, previous) { previous = it; replacement = it }
            OutlinedTextField(replacement, { replacement = it }, label = { Text("名称") }, singleLine = true)
            if (key != "locations") Text("停用后现有条目保留原分类。", style = MaterialTheme.typography.bodySmall)
        }
    }, dismissButton = {
        if (key != "locations" && previous.isNotBlank()) TextButton(onClick = { apply(previous, "") }) { Text("停用") }
        else TextButton(onClick = dismiss) { Text("取消") }
    }, confirmButton = {
        Button(enabled = replacement.isNotBlank() && replacement.trim() != previous,
            onClick = { apply(previous, replacement.trim()) }) { Text("保存") }
    })
}

@Composable
private fun ConnectionDialog(client: DavClient, dismiss: () -> Unit, save: (DavSettings) -> Unit) {
    val initial = remember { client.load() }
    var address by rememberSaveable { mutableStateOf(initial.address) }
    var user by rememberSaveable { mutableStateOf(initial.user) }
    var password by remember { mutableStateOf(initial.password) }
    var folder by rememberSaveable { mutableStateOf(initial.folder) }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = dismiss, title = { Text("WebDAV 连接") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(address, { address = it; invalid = false }, label = { Text("HTTPS 服务器地址") },
                singleLine = true, isError = invalid, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            OutlinedTextField(user, { user = it }, label = { Text("用户名") }, singleLine = true)
            OutlinedTextField(password, { password = it }, label = { Text("应用密码") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            OutlinedTextField(folder, { folder = it; invalid = false }, label = { Text("已有的远端目录（可选）") }, singleLine = true)
            if (invalid) Text("请检查 HTTPS 地址和目录。", color = MaterialTheme.colorScheme.error)
        }
    }, dismissButton = { TextButton(onClick = dismiss) { Text("取消") } }, confirmButton = {
        Button(enabled = address.isNotBlank(), onClick = {
            val config = DavSettings(address.trim(), user.trim(), password, folder.trim())
            if (runCatching { config.root() }.isSuccess) save(config) else invalid = true
        }) { Text("保存") }
    })
}
