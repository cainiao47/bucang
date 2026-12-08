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
    return rectangleArea(centimetres(length), centimetres(width))
}

internal fun centimetres(value: String) = Measure.METRE.parse(value, true)?.takeIf { it > 0 }
internal fun formatCm(value: Long) = BigDecimal.valueOf(value, 1).stripTrailingZeros().toPlainString()

internal fun rectangleArea(length: Long?, width: Long?): Long? =
    if (length != null && width != null && length > 0 && width > 0 && length <= Long.MAX_VALUE / width)
        length * width else null

internal fun validRectangle(length: Long?, width: Long?, balance: Long?): Boolean =
    length == null || width == null || rectangleArea(length, width)?.let { balance == null || it <= balance } == true

internal fun normalizeTags(input: String) = input.split(',', '，', '、', '\n')
    .map(String::trim).filter(String::isNotEmpty).distinctBy { it.lowercase() }.joinToString("、")

val fabricTypes = linkedMapOf(
    "面料" to listOf("帆布", "牛仔", "府绸", "针织"),
    "里料" to listOf("棉里料", "涤纶里料"),
    "衬料" to listOf("梭织粘合衬", "针织粘合衬", "无纺粘合衬", "非粘合衬", "铺棉"),
)
