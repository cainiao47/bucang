package io.github.cainiao47.bucang

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AreaQuantityFields(
    direct: Boolean, setDirect: (Boolean) -> Unit, cm: Boolean, setCm: (Boolean) -> Unit,
    length: String, setLength: (String) -> Unit, width: String, setWidth: (String) -> Unit,
    area: String, setArea: (String) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!direct, { setDirect(false) }, label = { Text("长 × 宽") })
        FilterChip(direct, { setDirect(true) }, label = { Text("直接输入面积") })
    }
    if (direct) {
        QuantityField(area, setArea, "面积（平方米）", area.isNotBlank() && Measure.AREA.parse(area) == null,
            Modifier.fillMaxWidth())
    } else {
        val canConvert = (length.isBlank() || dimensionMm(length, cm) != null) &&
            (width.isBlank() || dimensionMm(width, cm) != null)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(cm, { if (!cm) setCm(true) }, enabled = cm || canConvert, label = { Text("厘米") })
            FilterChip(!cm, { if (cm) setCm(false) }, enabled = !cm || canConvert, label = { Text("米") })
        }
        if (!canConvert) Text("请先修正长宽数值，再切换单位。")
        val unit = if (cm) "厘米" else "米"
        QuantityField(length, setLength, "长度（$unit）", length.isNotBlank() && dimensionMm(length, cm) == null,
            Modifier.fillMaxWidth())
        QuantityField(width, setWidth, "宽度（$unit）", width.isNotBlank() && dimensionMm(width, cm) == null,
            Modifier.fillMaxWidth())
        areaOfDimensions(length, width, cm)?.let { Text("面积 ${Measure.AREA.format(it)} 平方米") }
    }
}
