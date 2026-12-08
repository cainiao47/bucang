package io.github.cainiao47.bucang

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MeasureTest {
    @Test fun areaUsesSquareMillimetresWithoutOverflow() {
        assertEquals(135_000L, areaOfCentimetres("45", "30"))
        assertNull(areaOfCentimetres("0", "30"))
        assertNull(areaOfCentimetres("99999999999", "99999999999"))
    }
    @Test fun centimetresDeductExactlyFromMetres() {
        val length = requireNotNull(Measure.METRE.parse("2.35"))
        val cut = requireNotNull(Measure.METRE.parse("35", centimetres = true))
        assertEquals("2", Measure.METRE.format(length - cut))
    }

    @Test fun yardAreaKeepsFractionalMillimetresUntilTheFinalResult() {
        assertEquals(914_400L, Measure.YARD.areaForWidth(1_000L, 1_000L))
        assertEquals(914L, Measure.YARD.areaForWidth(1L, 1_000L))
        assertEquals(500_000L, Measure.METRE.areaForWidth(500L, 1_000L))
        assertNull(Measure.YARD.areaForWidth(Long.MAX_VALUE, 2L))
        assertNull(Measure.YARD.areaForWidth(1L, 1L))
    }

    @Test fun balancePreviewHonoursInventoryLimits() {
        assertEquals(0L, adjustedBalance(5L, 5L, "USE"))
        assertNull(adjustedBalance(5L, 6L, "USE"))
        assertNull(adjustedBalance(Long.MAX_VALUE, 1L, "ADD"))
        assertNull(adjustedBalance(null, 1L, "ADD"))
        assertEquals(5L, adjustedBalance(null, 5L, "COUNT"))
        assertEquals(0L, adjustedBalance(null, 0L, "FINISH"))
    }

    @Test fun rectangularAreaIsTheSameInCentimetresAndMetres() {
        assertEquals(225_000L, areaOfDimensions("50", "45", inCentimetres = true))
        assertEquals(225_000L, areaOfDimensions("0.5", "0.45", inCentimetres = false))
        assertEquals("0.457", convertDimension("45.7", toCentimetres = false))
        assertEquals("45.7", convertDimension("0.457", toCentimetres = true))
        assertNull(areaOfDimensions("0.45", "", inCentimetres = false))
    }

    @Test fun invalidPrecisionAndOverflowAreRejected() {
        assertNull(Measure.PIECE.parse("1.5"))
        assertNull(Measure.METRE.parse("0.0001"))
        assertNull(Measure.YARD.parse("9223372036854775808"))
        assertNull(Measure.AREA.parse("-1"))
        assertEquals(480_000L, Measure.AREA.parse("0.48"))
    }
}
