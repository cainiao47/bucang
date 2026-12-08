package io.github.cainiao47.bucang

import java.io.OutputStream

internal fun writeInventoryCsv(output: OutputStream, fabrics: List<Fabric>) {
    output.bufferedWriter(Charsets.UTF_8).use { writer ->
        writer.write("\uFEFF")
        fun row(vararg values: String) {
            writer.write(values.joinToString(",") { value ->
                val safe = if (value.trimStart().firstOrNull() in listOf('=', '+', '-', '@') ||
                    value.firstOrNull() in listOf('\t', '\r', '\n')) "'$value" else value
                "\"" + safe.replace("\"", "\"\"") + "\""
            })
            writer.write("\r\n")
        }
        row("编号", "名称", "来源", "分类", "类型", "位置", "单位", "余量", "状态", "宽度厘米", "长度厘米", "标签", "型号或别名", "尺寸说明", "备注", "余料来源编号")
        fabrics.filterNot(Fabric::trashed).forEach { fabric ->
            val state = when {
                fabric.archived -> "已归档"
                fabric.remaining == null -> "待测量"
                fabric.remaining == 0L -> "已用完"
                fabric.isLowStock -> "低库存"
                else -> "在库"
            }
            val length = if (fabric.measure.isLength) fabric.remaining?.let(fabric.measure::millimetres) else fabric.lengthMm
            row(fabric.id.toString(), fabric.name, fabric.origin, fabric.category, fabric.type, fabric.location, fabric.measure.quantityLabel,
                fabric.remaining?.let(fabric.measure::format).orEmpty(), state, fabric.widthMm?.let(::formatCm).orEmpty(),
                length?.let(::formatCm).orEmpty(), fabric.tags, fabric.aliases, fabric.dimensions, fabric.notes,
                fabric.sourceId?.toString().orEmpty())
        }
    }
}
