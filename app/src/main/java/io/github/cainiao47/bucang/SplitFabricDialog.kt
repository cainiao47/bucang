package io.github.cainiao47.bucang

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun SplitFabricDialog(fabric: Fabric, model: InventoryModel, close: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("${fabric.name} · 余料") }
    var quantity by rememberSaveable { mutableStateOf("") }
    var width by rememberSaveable { mutableStateOf("") }
    var length by rememberSaveable { mutableStateOf("") }
    var asArea by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf(false) }
    val potentialArea = fabric.measure.isLength && fabric.widthMm != null
    val areaMode = potentialArea && asArea
    val available = fabric.remaining ?: 0L
    val amount = fabric.measure.parse(quantity)
    val widthMm = centimetres(width)
    val maximumWidth = fabric.widthMm?.takeIf { fabric.measure.isLength }
    val invalidWidth = width.isNotBlank() && (widthMm == null || (maximumWidth != null && widthMm > maximumWidth))
    val lengthMm = if (fabric.measure.isLength) null else centimetres(length)
    val canSplit = amount != null && amount in 1L..available && name.isNotBlank() &&
        !invalidWidth && (length.isBlank() || lengthMm != null) &&
        (!areaMode || fabric.measure.areaForWidth(amount, fabric.widthMm) != null) &&
        (fabric.measure != Measure.AREA || validRectangle(lengthMm, widthMm, amount))
    val scope = rememberCoroutineScope()
    CatalogDialog(onDismissRequest = { if (!busy) close() }, title = { Text("拆分余料") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("从 ${fabric.name} 移出一部分库存，生成带来源的新条目。")
                CatalogInput(name, { name = it }, label = { Text("余料名称") }, singleLine = true)
                Text("原条目余量 · ${fabric.balance}")
                QuantityField(quantity, { quantity = it }, "拆分量（${fabric.measure.quantityLabel}）",
                    quantity.isNotBlank() && (amount == null || amount !in 1L..available), Modifier.fillMaxWidth())
                if (potentialArea) FilterChip(areaMode, { asArea = !asArea; width = "" },
                    label = { Text("整幅裁下，按平方米登记") })
                if (areaMode) {
                    Text("按原布幅宽 ${formatCm(requireNotNull(fabric.widthMm))} cm 计算。")
                    fabric.measure.areaForWidth(amount, fabric.widthMm)?.let {
                        Text("余料面积 · ${Measure.AREA.format(it)} 平方米")
                    }
                } else {
                    QuantityField(width, { width = it }, "余料宽度（厘米，选填）",
                        invalidWidth, Modifier.fillMaxWidth())
                    if (widthMm != null && maximumWidth != null && widthMm > maximumWidth)
                        Text("余料宽度不能超过原布幅宽。", color = MaterialTheme.colorScheme.error)
                    if (!fabric.measure.isLength) QuantityField(length, { length = it }, "余料长度（厘米，选填）",
                        length.isNotBlank() && lengthMm == null, Modifier.fillMaxWidth())
                }
                if (fabric.measure == Measure.AREA && !validRectangle(lengthMm, widthMm, amount))
                    Text("余料长宽乘积不能超过拆分面积。", color = MaterialTheme.colorScheme.error)
                if (error) Text("拆分未完成，请核对原条目余量后重试。", color = MaterialTheme.colorScheme.error)
            }
        }, confirmButton = {
            CatalogPrimaryButton(enabled = canSplit && !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        if (model.dao.split(fabric.id, requireNotNull(amount), name, widthMm, lengthMm, areaMode,
                            fabric.widthMm) != null) close()
                        else error = true
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { error = true }
                    finally { busy = false }
                }
            }) { Text("确认拆分") }
        }, dismissButton = { TextButton(enabled = !busy, onClick = close) { Text("取消") } })
}
