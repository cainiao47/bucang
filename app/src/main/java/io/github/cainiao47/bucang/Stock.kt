package io.github.cainiao47.bucang

import java.math.BigDecimal

enum class Measure(val label: String, private val scale: Int, val suggestions: List<String>) {
    METRE("米", 3, listOf("0.1", "0.25", "0.5", "1")),
    YARD("码", 3, listOf("0.25", "0.5", "1", "2")),
    PIECE("块", 0, listOf("1", "2", "3")),
    AREA("面积", 6, listOf("0.05", "0.1", "0.25", "0.5"));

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

    val quantityLabel get() = if (this == AREA) "平方米" else label

    val isLength get() = this == METRE || this == YARD

    fun millimetres(value: Long): Long? = when (this) {
        METRE -> value
        YARD -> BigDecimal.valueOf(value, scale).multiply(BigDecimal("914.4"))
            .setScale(0, java.math.RoundingMode.DOWN).longValueExact()
        else -> null
    }

    fun areaForWidth(amount: Long?, width: Long?): Long? {
        if (amount == null || width == null || amount <= 0 || width <= 0) return null
        return when (this) {
            METRE -> rectangleArea(amount, width)
            YARD -> try {
                BigDecimal.valueOf(amount, scale).multiply(BigDecimal("914.4"))
                    .multiply(BigDecimal.valueOf(width)).setScale(0, java.math.RoundingMode.DOWN)
                    .longValueExact().takeIf { it > 0 }
            } catch (_: ArithmeticException) {
                null
            }
            else -> null
        }
    }

    fun format(value: Long): String = BigDecimal.valueOf(value, scale).stripTrailingZeros().toPlainString()
}

internal fun adjustedBalance(before: Long?, amount: Long, operation: String): Long? = when (operation) {
    "USE" -> before?.takeIf { amount in 1L..it }?.minus(amount)
    "ADD" -> before?.takeIf { amount in 1L..(Long.MAX_VALUE - it) }?.plus(amount)
    "COUNT" -> amount.takeIf { it >= 0 }
    "FINISH" -> 0L.takeIf { amount == 0L }
    else -> null
}

internal fun areaOfCentimetres(length: String, width: String): Long? =
    areaOfDimensions(length, width, inCentimetres = true)

internal fun dimensionMm(value: String, inCentimetres: Boolean) =
    Measure.METRE.parse(value, centimetres = inCentimetres)?.takeIf { it > 0 }

internal fun areaOfDimensions(length: String, width: String, inCentimetres: Boolean): Long? =
    rectangleArea(dimensionMm(length, inCentimetres), dimensionMm(width, inCentimetres))

internal fun convertDimension(value: String, toCentimetres: Boolean): String =
    dimensionMm(value, !toCentimetres)?.let { if (toCentimetres) formatCm(it) else Measure.METRE.format(it) }.orEmpty()

internal fun centimetres(value: String) = Measure.METRE.parse(value, true)?.takeIf { it > 0 }
internal fun formatCm(value: Long) = BigDecimal.valueOf(value, 1).stripTrailingZeros().toPlainString()

internal fun rectangleArea(length: Long?, width: Long?): Long? =
    if (length != null && width != null && length > 0 && width > 0 && length <= Long.MAX_VALUE / width)
        length * width else null

internal fun validRectangle(length: Long?, width: Long?, balance: Long?): Boolean =
    length == null || width == null || rectangleArea(length, width)?.let { balance == null || it <= balance } == true

internal fun normalizeTags(input: String) = input.split(',', '，', '、', '\n')
    .map(String::trim).filter(String::isNotEmpty).distinctBy { it.lowercase() }.joinToString("、")

internal val fabricOrigins = listOf("进口", "国产")
internal val fabricTypes = linkedMapOf(
    "布料" to listOf("牛津布", "8安帆布", "细帆布", "斜纹棉布", "平纹棉布", "20支棉布", "40支棉布", "双层纱"),
    "衬/辅棉" to listOf("中统 - 520", "中统 - 702", "中统 - 420", "中统 - 800", "200g - 辅棉", "400g - 辅棉", "sqq - 软妹衬"),
)
