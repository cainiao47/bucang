package io.github.cainiao47.bucang

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun InventoryOptionsScreen(model: InventoryModel, prefs: JSONObject, entries: List<Fabric>,
                                  locations: Boolean = false, back: () -> Unit) {
    var origin by rememberSaveable { mutableStateOf("国产") }
    var category by rememberSaveable { mutableStateOf("布料") }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf(false) }
    val noun = if (locations) "位置" else "类型"
    val key = if (locations) "locations" else typePreference(origin, category)
    val options = if (locations) (prefs.values(key) + entries.map(Fabric::location))
        .filter(String::isNotBlank).distinct().sorted() else prefs.types(origin, category)
    val scope = rememberCoroutineScope()
    val counts = remember(entries, origin, category, locations) {
        if (locations) entries.groupingBy(Fabric::location).eachCount()
        else entries.filter { it.origin == origin && it.category == category }.groupingBy(Fabric::type).eachCount()
    }
    BackHandler { if (!busy) back() }
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = { CatalogTopBar(if (locations) "管理存放位置" else "管理布料类型", back, backEnabled = !busy) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxWidth(), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    if (locations) Text("在这里添加常用位置，也可统一修改库存中已有的位置。",
                        style = MaterialTheme.typography.bodyMedium)
                    else {
                        Text("先选来源和分类，再管理这一组的类型。", style = MaterialTheme.typography.bodyMedium)
                        CatalogFieldChoice("一级来源", fabricOrigins, origin) { origin = it }
                        CatalogFieldChoice("二级分类", (prefs.categories() + entries.map(Fabric::category)).distinct(), category) { category = it }
                    }
                    CatalogPrimaryButton(onClick = { editing = ""; error = false }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text("＋ 添加$noun")
                    }
                    if (options.isEmpty()) Text(if (locations) "暂无存放位置。" else "这一组暂无类型。")
                }
                items(options, key = { it }) { name ->
                    Surface(modifier = Modifier.catalogRowRelief(catalogPanelShape),
                        color = MaterialTheme.colorScheme.catalogPanelColor, shape = catalogPanelShape) {
                        ListItem(headlineContent = { Text(name) },
                            supportingContent = { Text("${counts[name] ?: 0} 条库存记录") },
                            trailingContent = {
                                Row {
                                    TextButton(enabled = !busy, onClick = { editing = name; error = false }) { Text("改名") }
                                    TextButton(enabled = !busy, onClick = { deleting = name; error = false }) { Text("删除") }
                                }
                            })
                    }
                }
            }
        }
    }
    editing?.let { original ->
        var text by rememberSaveable(key, original) { mutableStateOf(original) }
        val name = text.trim()
        val valid = name.isNotEmpty() && name != "全部" && name != original &&
            options.none { it != original && it.equals(name, ignoreCase = true) }
        CatalogDialog(onDismissRequest = { if (!busy) editing = null }, title = { Text(if (original.isEmpty()) "添加$noun" else "改名") },
            text = {
                Column {
                    CatalogInput(text, { text = it.take(60); error = false }, label = { Text("${noun}名称") }, singleLine = true)
                    if (original.isNotEmpty()) Text("改名会更新使用该${noun}的库存记录。")
                    if (error) Text("保存失败，请重试。", color = MaterialTheme.colorScheme.error)
                }
            }, confirmButton = {
                CatalogPrimaryButton(enabled = valid && !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            if (original.isNotEmpty()) {
                                if (locations) model.dao.renameLocation(original, name)
                                else model.dao.renameType(origin, category, original, name)
                            }
                            val next = if (original.isEmpty()) options + name else options.map { if (it == original) name else it }
                            model.preference(key, JSONArray(next))
                            editing = null
                        } catch (cancel: CancellationException) { throw cancel }
                        catch (_: Exception) { error = true }
                        finally { busy = false }
                    }
                }) { Text("保存") }
            }, dismissButton = { TextButton(enabled = !busy, onClick = { editing = null }) { Text("取消") } })
    }
    deleting?.let { name ->
        CatalogDialog(onDismissRequest = { if (!busy) deleting = null }, title = { Text("删除$noun $name？") },
            text = {
                Column {
                    Text(if (locations) "会清空 ${counts[name] ?: 0} 个相关条目的存放位置，布料和用布记录仍会保留。"
                        else "该类型将从新建条目的选项中移除。已有条目的类型和库存记录会保留，仍可筛选。")
                    if (error) Text("删除失败，请重试。", color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                CatalogPrimaryButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            if (locations) model.dao.renameLocation(name, "")
                            model.preference(key, JSONArray(options - name))
                            deleting = null
                        } catch (cancel: CancellationException) { throw cancel }
                        catch (_: Exception) { error = true }
                        finally { busy = false }
                    }
                }) { Text("删除$noun") }
            }, dismissButton = { TextButton(enabled = !busy, onClick = { deleting = null }) { Text("取消") } })
    }
}
