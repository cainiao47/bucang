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

    @Test fun invalidPrecisionAndOverflowAreRejected() {
        assertNull(Measure.PIECE.parse("1.5"))
        assertNull(Measure.METRE.parse("0.0001"))
        assertNull(Measure.BOLT.parse("9223372036854775808"))
        assertNull(Measure.AREA.parse("-1"))
        assertEquals(480_000L, Measure.AREA.parse("0.48"))
    }
}
