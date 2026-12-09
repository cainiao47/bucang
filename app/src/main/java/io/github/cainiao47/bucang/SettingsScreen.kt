package io.github.cainiao47.bucang

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
internal fun SettingsScreen(
    model: InventoryModel, prefs: JSONObject, entries: List<Fabric>, restart: () -> Unit, back: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    val busy = working || model.restoringBackup
    var message by rememberSaveable { mutableStateOf("") }
    var manageLocations by rememberSaveable { mutableStateOf(false) }
    var localCopies by remember { mutableStateOf<List<BackupCopy>?>(null) }
    val autoBackups = remember(context) { AutoBackups(context.applicationContext) }
    var showDav by rememberSaveable { mutableStateOf(false) }
    var remote by remember { mutableStateOf<List<String>?>(null) }
    var recent by remember { mutableStateOf(model.prefs().optLong("last-backup")) }
    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    var editBackground by rememberSaveable { mutableStateOf(false) }
    var editPalette by rememberSaveable { mutableStateOf(false) }
    var manageTypes by rememberSaveable { mutableStateOf(false) }
    var autoTarget by rememberSaveable { mutableStateOf<BackupTarget?>(null) }
    val appearanceScroll = rememberScrollState()
    val activeDesign = LocalCatalogDesign.current
    var pendingDesign by rememberSaveable { mutableStateOf<String?>(null) }
    var designError by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = busy || page != null) { if (!busy) { page = null; message = "" } }

    LaunchedEffect(model.restoreMessage) {
        model.restoreMessage?.let {
            message = it
            recent = model.prefs().optLong("last-backup")
            model.restoreMessage = null
        }
    }

    fun work(task: suspend () -> Unit) {
        if (busy) return
        working = true
        message = ""
        scope.launch {
            try { task() }
            catch (cancel: CancellationException) { throw cancel }
            catch (e: Exception) {
                message = e.message?.takeIf { it.startsWith("WebDAV 返回 HTTP") || it in setOf(
                    "备份格式版本不受支持", "照片校验失败", "库存中有缺失照片", "无法保存恢复前备份",
                    "备份最多可包含 20,000 张照片",
                    "请输入不带账户或查询参数的 HTTPS 地址") }
                    ?: "操作失败。请检查文件、存储空间或 WebDAV 配置后重试。"
            } finally { working = false }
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
                    val out = requireNotNull(context.contentResolver.openOutputStream(uri, "wt"))
                    out.use { target -> temp.inputStream().use { source -> source.copyTo(target) } }
                } finally { temp.delete() }
            }
            noteBackup()
            message = "备份已导出"
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work {
            model.pendingBackup = model.backup.read { requireNotNull(context.contentResolver.openInputStream(uri)) }
        }
    }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) work {
            withContext(Dispatchers.IO) {
                val stock = model.dao.allFabrics()
                requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { writeInventoryCsv(it, stock) }
            }
            message = "CSV 盘点表已导出"
        }
    }


    fun returnToIndex() {
        page = null
        message = ""
    }

    autoTarget?.let { target ->
        AutomaticBackupScreen(model, target, back = { autoTarget = null }, restore = { backup ->
            model.pendingBackup = backup
            autoTarget = null
        })
        return
    }
    if ((manageTypes || manageLocations) && page == SettingsPage.Inventory) {
        InventoryOptionsScreen(model, prefs, entries, locations = manageLocations) {
            manageTypes = false
            manageLocations = false
        }
        return
    }
    if (editBackground && page == SettingsPage.Appearance) {
        CatalogBackgroundScreen(model.catalogBackground) { editBackground = false }
        return
    }
    if (editPalette && page == SettingsPage.Appearance) {
        CustomPaletteScreen(prefs.customPalette(), back = { editPalette = false }) { seed ->
            model.replacePrefs(model.prefs().put("palette", CatalogTheme.Custom.label)
                .put(CUSTOM_PALETTE_KEY, seed.toJson()))
            editPalette = false
        }
        return
    }
    if (page == SettingsPage.About) {
        AboutScreen(::returnToIndex)
        return
    }

    val currentPage = page
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = { CatalogTopBar(currentPage?.title ?: "设置",
            back = if (currentPage == null) back else ::returnToIndex, backEnabled = !busy) }) { padding ->
        key(currentPage) {
            val scroll = if (currentPage == SettingsPage.Appearance) appearanceScroll else rememberScrollState()
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(scroll),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 660.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (currentPage) {
                        null -> SettingsSection {
                            for (destination in SettingsPage.entries) {
                                if (destination != SettingsPage.Appearance) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                                val summary = when (destination) {
                                    SettingsPage.Appearance -> "${activeDesign.label} · ${CatalogTheme.fromLabel(prefs.optString("palette")).label}"
                                    SettingsPage.Inventory -> "计量单位、位置、布料类型和快捷用量"
                                    SettingsPage.Backup -> "导入、导出与恢复"
                                    SettingsPage.WebDav -> "远程备份与连接设置"
                                    SettingsPage.About -> "布仓 ${BuildConfig.VERSION_NAME}"
                                }
                                SettingsLink(destination.title, summary = summary) { page = destination }
                            }
                        }
                        SettingsPage.Appearance -> {
                            val background by model.catalogBackground.options.collectAsState()
                            SettingsSection("界面风格") {
                                Text("选择后可重启应用。配色、背景与库存保留。",
                                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Column(Modifier.selectableGroup()) {
                                    CatalogDesign.entries.forEach { design ->
                                        ListItem(headlineContent = { Text(design.label) },
                                            supportingContent = { Text(design.description) },
                                            trailingContent = { RadioButton(selected = design == activeDesign, onClick = null) },
                                            colors = settingsItemColors(),
                                            modifier = Modifier.selectable(selected = design == activeDesign, enabled = !busy,
                                                role = Role.RadioButton, onClick = {
                                                    if (design != activeDesign) {
                                                        designError = false
                                                        pendingDesign = design.id
                                                    }
                                                }))
                                    }
                                }
                            }
                            SettingsSection {
                                SettingsLink("自定义背景", summary = when {
                                    !background.hasImage -> "为库存首页选择图片"
                                    background.enabled -> "已启用"
                                    else -> "已关闭"
                                }) { editBackground = true }
                            }
                            val active = CatalogTheme.fromLabel(prefs.optString("palette"))
                            val mode = prefs.optString("mode", "跟随系统")
                            val dark = mode == "深色" || (mode == "跟随系统" && isSystemInDarkTheme())
                            SettingsSection("配色") {
                                Column(Modifier.selectableGroup()) {
                                    for (theme in CatalogTheme.presets) {
                                        val swatch = catalogColors(theme, dark)
                                        ListItem(headlineContent = { Text(theme.label) },
                                            leadingContent = { PaletteSwatches(swatch) },
                                            trailingContent = { RadioButton(selected = theme == active, onClick = null) },
                                            colors = settingsItemColors(),
                                            modifier = Modifier.selectable(selected = theme == active, role = Role.RadioButton,
                                                onClick = { model.preference("palette", theme.label) }))
                                    }
                                }
                                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                                val custom = catalogColors(CatalogTheme.Custom, dark, prefs.customPalette())
                                ListItem(headlineContent = { Text("自定义") },
                                    supportingContent = { Text(if (active == CatalogTheme.Custom) "当前配色 · 点击编辑"
                                        else "调节色相、饱和度和明度") },
                                    leadingContent = { PaletteSwatches(custom) },
                                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                                    colors = settingsItemColors(),
                                    modifier = Modifier.clickable(role = Role.Button) { editPalette = true })
                            }
                            SettingsSection("显示") {
                                Column(Modifier.selectableGroup()) {
                                    for (option in listOf("跟随系统", "浅色", "深色")) {
                                        ListItem(headlineContent = { Text(option) },
                                            trailingContent = { RadioButton(selected = option == mode, onClick = null) },
                                            colors = settingsItemColors(),
                                            modifier = Modifier.selectable(selected = option == mode, role = Role.RadioButton,
                                                onClick = { model.preference("mode", option) }))
                                    }
                                }
                                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                                val motion = prefs.optBoolean("motion", true)
                                ListItem(headlineContent = { Text("界面动效") },
                                    trailingContent = { Switch(checked = motion, onCheckedChange = null) },
                                    colors = settingsItemColors(),
                                    modifier = Modifier.toggleable(value = motion, role = Role.Switch,
                                        onValueChange = { model.preference("motion", it) }))
                            }
                        }
                        SettingsPage.Inventory -> {
                            SettingsSection("计量与分类") {
                                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                                    Choice("默认计量单位", Measure.entries.map(Measure::label),
                                        Measure.valueOf(prefs.defaultMeasure()).label) { label ->
                                        model.preference("default-unit", Measure.entries.first { it.label == label }.name)
                                    }
                                }
                                SettingsLink("管理存放位置", enabled = !busy) { manageLocations = true }
                                SettingsLink("管理布料类型", "按来源和分类添加、改名或删除类型。", enabled = !busy) {
                                    manageTypes = true
                                }
                            }
                            SettingsSection("快捷用量") {
                                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("这些数值会显示在「用布／管理余量」面板。点一下即可填入用量，确认后才会修改库存。",
                                        style = MaterialTheme.typography.bodyMedium)
                                    for (measure in Measure.entries) key(measure) {
                                        var quick by rememberSaveable {
                                            mutableStateOf(prefs.optString("quick-${measure.name}", measure.suggestions.joinToString(",")))
                                        }
                                        val valid = quick.isBlank() || quick.split(',', '，').all { (measure.parse(it) ?: 0) > 0 }
                                        CatalogInput(quick, { quick = it }, Modifier.fillMaxWidth(),
                                            label = { Text("${measure.quantityLabel}（逗号分隔）") }, isError = !valid,
                                            trailingIcon = { TextButton(enabled = valid, onClick = {
                                                quick = quick.replace('，', ',')
                                                model.preference("quick-${measure.name}", quick)
                                            }) { Text("保存") } }, singleLine = true)
                                    }
                                }
                            }
                        }
                        SettingsPage.Backup -> {
                            SettingsSection("备份与恢复") {
                                if (recent > 0) Text("最近备份 ${DateFormat.getDateTimeInstance().format(Date(recent))}",
                                    Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    style = MaterialTheme.typography.bodyMedium)
                                SettingsLink("完整备份（ZIP）", summary = "保存布料、照片、流水和应用偏好。", enabled = !busy) {
                                    export.launch("bucang-${timestamp()}-${UUID.randomUUID().toString().take(8)}.zip")
                                }
                                SettingsLink("从 ZIP 恢复手动备份", "选择设备上的 ZIP 文件。", enabled = !busy) {
                                    import.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed"))
                                }
                                SettingsLink("恢复本地自动备份", "从已配置的备份目录选择一份记录。", enabled = !busy) {
                                    work {
                                        localCopies = withContext(Dispatchers.IO) {
                                            autoBackups.localCopies(autoBackups.load(BackupTarget.Local).folder)
                                                .filter { isAutomaticBackup(it.name) }
                                        }
                                    }
                                }
                                SettingsLink("恢复上次导入前库存",
                                    enabled = !busy && File(context.filesDir, "before-restore.zip").isFile) {
                                    work {
                                        model.pendingBackup = model.backup.read {
                                            File(context.filesDir, "before-restore.zip").inputStream()
                                        }
                                    }
                                }
                                SettingsLink("本地自动备份", "设置周期、目录与保留份数。", enabled = !busy) {
                                    autoTarget = BackupTarget.Local
                                }
                            }
                            SettingsSection("导出盘点表") {
                                SettingsLink("导出盘点表（CSV）", summary = "在 Excel 或 WPS 中查看、统计和打印库存。",
                                    enabled = !busy) { exportCsv.launch("布仓盘点_${timestamp()}.csv") }
                            }
                        }
                        SettingsPage.WebDav -> SettingsSection {
                            SettingsLink("连接设置", enabled = !busy) { showDav = true }
                            SettingsLink("WebDAV 自动备份", "设置周期、远程目录与保留份数。", enabled = !busy) {
                                autoTarget = BackupTarget.WebDav
                            }
                            SettingsLink("测试连接", enabled = !busy) {
                                work {
                                    val files = model.dav.list(model.dav.load())
                                    message = "连接成功，可用备份 ${files.size} 份"
                                }
                            }
                            SettingsLink("立即备份", enabled = !busy) {
                                work {
                                    withTemp(context) { file ->
                                        withContext(Dispatchers.IO) { file.outputStream().use { model.backup.write(it) } }
                                        val suffix = UUID.randomUUID().toString().take(8)
                                        model.dav.upload(model.dav.load(), "bucang-${timestamp()}-$suffix.zip", file)
                                    }
                                    noteBackup()
                                    message = "已上传 WebDAV 备份"
                                }
                            }
                            SettingsLink("查看历史", enabled = !busy) {
                                work { remote = model.dav.list(model.dav.load()) }
                            }
                        }
                        SettingsPage.About -> Unit
                    }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (message.isNotEmpty()) Surface(shape = catalogShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Text(message, Modifier.fillMaxWidth().padding(14.dp))
                    }
                }
            }
        }
    }

    localCopies?.let { copies ->
        AutomaticCopyPicker(copies, dismiss = { localCopies = null }) { copy ->
            localCopies = null
            work {
                model.pendingBackup = model.backup.read { autoBackups.openLocal(copy) }
            }
        }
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
        CatalogDialog(onDismissRequest = { remote = null }, title = { Text("WebDAV 历史备份") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (items.isEmpty()) Text("远端目录没有布仓备份。")
                    items.forEach { name ->
                        TextButton(onClick = {
                            remote = null
                            work {
                                withTemp(context) { file ->
                                    model.dav.download(model.dav.load(), name, file)
                                    model.pendingBackup = model.backup.read(file::inputStream)
                                }
                            }
                        }) { Text(name) }
                    }
                }
            }, confirmButton = { TextButton(onClick = { remote = null }) { Text("关闭") } })
    }
    pendingDesign?.takeIf { page == SettingsPage.Appearance }?.let { id ->
        val design = CatalogDesign.fromId(id)
        CatalogDialog(onDismissRequest = { if (!busy) pendingDesign = null },
            title = { Text("切换到「${design.label}」？") },
            text = { Text(if (designError) "未能保存或重新打开布仓，请重试。"
                else "布仓将重新打开并返回库存首页。") },
            confirmButton = {
                CatalogPrimaryButton(enabled = !busy, onClick = {
                    working = true
                    designError = false
                    scope.launch {
                        try {
                            if (model.saveCatalogDesign(design)) restart() else designError = true
                        } catch (cancel: CancellationException) { throw cancel }
                        catch (_: Exception) { designError = true }
                        finally { working = false }
                    }
                }) { Text("重启并应用") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { pendingDesign = null }) { Text("取消") } })
    }
    model.pendingBackup?.let { data ->
        CatalogDialog(onDismissRequest = { if (!busy) model.pendingBackup = null }, title = { Text("恢复备份") },
            text = { Text("备份时间 ${DateFormat.getDateTimeInstance().format(Date(data.created))}\n" +
                "${data.fabrics.size} 条布料（回收站 ${data.fabrics.count(Fabric::trashed)} 条）\n" +
                "${data.photoCount} 张照片、${data.events.size} 条库存流水\n\n" +
                "恢复会替换当前库存与配色等偏好，同时保留一份恢复前备份。自定义背景图片保存在当前设备。") },
            confirmButton = {
                CatalogPrimaryButton(enabled = !busy, onClick = {
                    message = ""
                    model.restorePendingBackup()
                }) { Text("确认恢复") }
            }, dismissButton = { TextButton(onClick = { model.pendingBackup = null }, enabled = !busy) { Text("取消") } })
    }
}


private enum class SettingsPage(val title: String) {
    Appearance("外观"), Inventory("库存偏好"), Backup("本地备份"), WebDav("WebDAV"), About("关于应用")
}

@Composable
private fun settingsItemColors() = ListItemDefaults.colors(containerColor = Color.Transparent)

@Composable
private fun PaletteSwatches(swatch: ColorScheme) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (color in listOf(swatch.primary, swatch.primaryContainer)) {
            Surface(Modifier.size(16.dp), shape = CircleShape, color = color,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) { }
        }
    }
}

@Composable
private fun SettingsLink(title: String, summary: String? = null, enabled: Boolean = true, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val foreground = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f)
    ListItem(headlineContent = { Text(title, color = foreground) },
        supportingContent = summary?.let { { Text(it) } },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = foreground) },
        colors = settingsItemColors(),
        modifier = Modifier.clickable(enabled = enabled, role = Role.Button, onClick = open))
}

@Composable
private fun SettingsSection(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    CatalogPanel(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 4.dp)) {
            if (title != null) Text(title, Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 8.dp),
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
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
private fun ConnectionDialog(client: DavClient, dismiss: () -> Unit, save: (DavSettings) -> Unit) {
    val initial = remember { client.load() }
    var address by rememberSaveable { mutableStateOf(initial.address) }
    var user by rememberSaveable { mutableStateOf(initial.user) }
    var password by remember { mutableStateOf(initial.password) }
    var folder by rememberSaveable { mutableStateOf(initial.folder) }
    var invalid by remember { mutableStateOf(false) }
    CatalogDialog(onDismissRequest = dismiss, title = { Text("WebDAV 连接") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CatalogInput(address, { address = it; invalid = false }, label = { Text("HTTPS 服务器地址") },
                singleLine = true, isError = invalid, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            CatalogInput(user, { user = it }, label = { Text("用户名") }, singleLine = true)
            CatalogInput(password, { password = it }, label = { Text("应用密码") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            CatalogInput(folder, { folder = it; invalid = false }, label = { Text("已有的远端目录（可选）") }, singleLine = true)
            if (invalid) Text("请检查 HTTPS 地址和目录。", color = MaterialTheme.colorScheme.error)
        }
    }, dismissButton = { TextButton(onClick = dismiss) { Text("取消") } }, confirmButton = {
        CatalogPrimaryButton(enabled = address.isNotBlank(), onClick = {
            val config = DavSettings(address.trim(), user.trim(), password, folder.trim())
            if (runCatching { config.root() }.isSuccess) save(config) else invalid = true
        }) { Text("保存") }
    })
}
