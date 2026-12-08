package io.github.cainiao47.bucang

import java.math.BigDecimal

enum class Measure(val label: String, private val scale: Int, val suggestions: List<String>) {
    METRE("米", 3, listOf("0.1", "0.25", "0.5", "1")),
    BOLT("匹", 0, listOf("1", "2", "3")),
    PIECE("块", 0, listOf("1", "2", "3")),
    AREA("平方米", 6, listOf("0.05", "0.1", "0.25", "0.5"));

    fun parse(input: String, centimetres: Boolean = false): Long? {
        val value = input.trim().replace('。', '.').replace(',', '.')
        if (value.length > 24 || !value.matches(Regex("[0-9]+(\\.[0-9]+)?"))) return null
        val places = if (this == METRE && centimetres) 1 else scale
        return try {
            BigDecimal(value).movePointRight(places).longValueExact()
        } catch (_: ArithmeticException) {
            null
        }
    }

    fun format(value: Long): String = BigDecimal.valueOf(value, scale).stripTrailingZeros().toPlainString()
}

internal fun areaOfCentimetres(length: String, width: String): Long? {
    val a = Measure.METRE.parse(length, centimetres = true) ?: return null
    val b = Measure.METRE.parse(width, centimetres = true) ?: return null
    if (a <= 0 || b <= 0 || a > Long.MAX_VALUE / b) return null
    return a * b
}

val fabricTypes = linkedMapOf(
    "面料" to listOf("帆布", "牛仔", "府绸", "针织"),
    "里料" to listOf("棉里料", "涤纶里料"),
    "衬料" to listOf("梭织粘合衬", "针织粘合衬", "无纺粘合衬", "非粘合衬", "铺棉"),
)
