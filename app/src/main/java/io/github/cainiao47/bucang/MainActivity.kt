package io.github.cainiao47.bucang

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.Room
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val palette = if (isSystemInDarkTheme()) darkColorScheme(primary = Color(0xFFE9C76B))
                else lightColorScheme(primary = Color(0xFF735909), surface = Color(0xFFFFFAEE))
            MaterialTheme(colorScheme = palette) { InventoryScreen(viewModel()) }
        }
    }
}

class InventoryModel(app: Application) : AndroidViewModel(app) {
    private val db = Room.databaseBuilder(app, InventoryDatabase::class.java, "inventory.db").build()
    val dao = db.inventory()
    val inventory = dao.observe()

    override fun onCleared() { db.close() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InventoryScreen(model: InventoryModel) {
    val entries by model.inventory.collectAsState(initial = emptyList())
    var query by rememberSaveable { mutableStateOf("") }
    var showFinished by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var usingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val gridState = rememberLazyGridState()
    val selected = entries.firstOrNull { it.id == selectedId }
    val visible = entries.filter { (showFinished || it.remaining != 0L) &&
        listOf(it.name, it.category, it.type, it.location, it.aliases).any { term ->
            term.contains(query.trim(), ignoreCase = true)
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("布仓") }, actions = {
        TextButton(onClick = { adding = true }) { Text("新增布料") }
    }) }) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            val wide = maxWidth >= 760.dp
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(),
                        label = { Text("搜索名称、型号、别名或位置") }, singleLine = true)
                    FilterChip(showFinished, { showFinished = !showFinished },
                        label = { Text("显示已用完") }, modifier = Modifier.padding(vertical = 6.dp))
                    if (visible.isEmpty()) Text(if (entries.isEmpty()) "还没有布料。点右上角新增。" else "没有符合条件的布料。")
                    LazyVerticalGrid(GridCells.Adaptive(154.dp), state = gridState,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 16.dp), modifier = Modifier.weight(1f)) {
                        items(visible, key = { it.id }) { fabric ->
                            ElevatedCard(onClick = { selectedId = fabric.id }) {
                                Column(Modifier.padding(14.dp)) {
                                    Text(fabric.name, style = MaterialTheme.typography.titleMedium)
                                    Text(fabric.balance, color = MaterialTheme.colorScheme.primary)
                                    Text(listOf(fabric.category, fabric.location).filter { it.isNotBlank() }.joinToString(" · "))
                                    TextButton(onClick = { usingId = fabric.id },
                                        enabled = (fabric.remaining ?: 0L) > 0) { Text("用布") }
                                }
                            }
                        }
                    }
                }
                if (wide) {
                    Surface(Modifier.weight(0.7f).fillMaxHeight(), color = MaterialTheme.colorScheme.surfaceVariant) {
                        if (selected == null) Box(Modifier.padding(20.dp)) { Text("选择一块布料查看详情") }
                        else FabricDetails(selected, model.dao, Modifier.padding(20.dp))
                    }
                }
            }
            if (!wide && selected != null && usingId == null) {
                AlertDialog(onDismissRequest = { selectedId = null },
                    title = { Text(selected.name) }, text = { FabricDetails(selected, model.dao) },
                    confirmButton = { TextButton(onClick = { selectedId = null }) { Text("关闭") } },
                    dismissButton = { TextButton(onClick = { usingId = selected.id },
                        enabled = (selected.remaining ?: 0L) > 0) { Text("用布") } })
            }
        }
    }
    if (adding) AddFabric(model.dao) { adding = false }
    entries.firstOrNull { it.id == usingId }?.let { fabric ->
        key(fabric.id) { UseFabric(fabric, model.dao) { usingId = null } }
    }
}

@Composable
private fun FabricDetails(fabric: Fabric, dao: InventoryDao, modifier: Modifier = Modifier) {
    val history by remember(fabric.id, dao) { dao.history(fabric.id) }.collectAsState(initial = emptyList())
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(fabric.name, style = MaterialTheme.typography.titleMedium)
        Text("余量 ${fabric.balance}")
        Text(listOf(fabric.category, fabric.type, fabric.location).filter { it.isNotBlank() }.joinToString(" · "))
        if (fabric.aliases.isNotBlank()) Text("型号或别名 ${fabric.aliases}")
        HorizontalDivider()
        Text("用量记录")
        if (history.isEmpty()) Text("暂无记录")
        for (event in history) {
            Text("扣减 ${fabric.measure.format(event.quantity)} ${fabric.measure.label}，剩 ${fabric.measure.format(event.previous - event.quantity)}")
        }
    }
}

@Composable
private fun AddFabric(dao: InventoryDao, close: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("面料") }
    var subtype by rememberSaveable { mutableStateOf("") }
    var unit by rememberSaveable { mutableStateOf(Measure.METRE.name) }
    var quantity by rememberSaveable { mutableStateOf("") }
    var aliases by rememberSaveable { mutableStateOf("") }
    var location by rememberSaveable { mutableStateOf("") }
    var cm by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf(false) }
    val measure = Measure.valueOf(unit)
    val value = measure.parse(quantity, cm)
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = { if (!busy) close() }, title = { Text("新增布料") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text("布料名称") }, singleLine = true)
            Choice("大类", fabricTypes.keys.toList(), category) { category = it; subtype = "" }
            Choice("类型（可选）", listOf("") + fabricTypes.getValue(category), subtype) { subtype = it }
            OutlinedTextField(aliases, { aliases = it }, label = { Text("型号或别名") }, singleLine = true)
            OutlinedTextField(location, { location = it }, label = { Text("存放位置") }, singleLine = true)
            Choice("计量单位", Measure.entries.map { it.label }, measure.label) { label ->
                unit = Measure.entries.first { it.label == label }.name
                quantity = ""
                cm = false
            }
            if (measure == Measure.METRE) FilterChip(cm, { cm = !cm; quantity = "" }, label = { Text("按厘米录入") })
            QuantityField(quantity, { quantity = it }, if (cm) "余量（厘米）" else "余量（${measure.label}）",
                quantity.isNotBlank() && value == null)
            if (error) Text("保存失败，请重试。", color = MaterialTheme.colorScheme.error)
        }
    }, dismissButton = { TextButton(onClick = close, enabled = !busy) { Text("取消") } }, confirmButton = {
        Button(enabled = !busy && name.isNotBlank() && (quantity.isBlank() || value != null), onClick = {
            busy = true
            val item = Fabric(name = name.trim(), category = category, type = subtype,
                location = location.trim(), aliases = aliases.trim(), unit = unit, remaining = value)
            scope.launch {
                try { dao.add(item); close() }
                catch (_: android.database.SQLException) { error = true }
                finally { busy = false }
            }
        }) { Text("保存") }
    })
}

@Composable
private fun Choice(label: String, options: List<String>, chosen: String, select: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text("$label · ${chosen.ifEmpty { "未选" }}") }
        DropdownMenu(open, { open = false }) {
            for (option in options) DropdownMenuItem(text = { Text(option.ifEmpty { "未选" }) }, onClick = {
                select(option)
                open = false
            })
        }
    }
}

@Composable
private fun UseFabric(fabric: Fabric, dao: InventoryDao, close: () -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    var cm by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    val measure = fabric.measure
    val quantity = measure.parse(input, cm)
    val available = fabric.remaining ?: 0
    val valid = quantity != null && quantity in 1L..available
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = { if (!busy) close() }, title = { Text("用布 · ${fabric.name}") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("当前余量 ${fabric.balance}")
            Choice("快捷用量", measure.suggestions, "") { cm = false; input = it; failed = false }
            if (measure == Measure.METRE) FilterChip(cm, { cm = !cm; input = "" }, label = { Text("按厘米输入") })
            QuantityField(input, { input = it; failed = false }, "用量（${if (cm) "厘米" else measure.label}）",
                input.isNotBlank() && !valid)
            if (valid && quantity != null) Text("扣减后剩 ${measure.format(available - quantity)} ${measure.label}")
            if (input.isNotBlank() && !valid) Text("请输入大于零且不超过余量的有效用量。")
            if (failed) Text("扣减失败，请核对最新余量后重试。", color = MaterialTheme.colorScheme.error)
        }
    }, dismissButton = { TextButton(onClick = close, enabled = !busy) { Text("取消") } }, confirmButton = {
        Button(enabled = valid && !busy, onClick = {
            busy = true
            scope.launch {
                try { if (dao.consume(fabric.id, requireNotNull(quantity))) close() else failed = true }
                catch (_: android.database.SQLException) { failed = true }
                finally { busy = false }
            }
        }) { Text("确认扣减") }
    })
}

@Composable
private fun QuantityField(value: String, change: (String) -> Unit, label: String, error: Boolean) {
    OutlinedTextField(value, change, label = { Text(label) }, singleLine = true, isError = error,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
}
