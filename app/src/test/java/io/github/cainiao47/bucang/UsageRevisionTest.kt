package io.github.cainiao47.bucang

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsageRevisionTest {
    private fun event(id: Long, operation: String, before: Long, amount: Long, after: Long, reverses: Long? = null) =
        Usage(id = id, fabricId = 1, quantity = amount, previous = before, createdAt = id,
            operation = operation, after = after, reverses = reverses)

    @Test fun editingUseReplaysLaterUseAndRestock() {
        val rows = listOf(event(1, "USE", 25, 5, 20), event(2, "ADD", 20, 3, 23), event(3, "USE", 23, 4, 19))
        val updated = requireNotNull(reviseUsageQuantity(rows, 8, 19))
        assertEquals(listOf(25L, 17L, 20L), updated.map(Usage::previous))
        assertEquals(listOf(17L, 20L, 16L), updated.map(Usage::result))
        assertEquals(listOf(8L, 3L, 4L), updated.map(Usage::quantity))
    }

    @Test fun actualCountResetsFollowingBalancesWithoutRewritingTheCount() {
        val rows = listOf(event(1, "USE", 25, 5, 20), event(2, "COUNT", 20, 18, 18), event(3, "USE", 18, 4, 14))
        val updated = requireNotNull(reviseUsageQuantity(rows, 8, 14))
        assertEquals(listOf(17L, 18L, 14L), updated.map(Usage::result))
        assertEquals(17L, updated[1].previous)
        assertEquals(rows.last(), updated.last())
    }

    @Test fun rejectsNegativeIntermediateBalanceAndAnUnmatchedCurrentBalance() {
        val rows = listOf(event(1, "USE", 10, 2, 8), event(2, "USE", 8, 5, 3), event(3, "ADD", 3, 10, 13))
        assertNull(reviseUsageQuantity(rows, 6, 13))
        assertNull(reviseUsageQuantity(rows, 2, 12))
    }

    @Test fun allowsAnUnrelatedUndoButRejectsEditingAnAlreadyReversedUse() {
        val original = event(1, "USE", 10, 2, 8)
        val later = event(2, "USE", 8, 3, 5)
        val reversal = event(3, "UNDO", 5, 3, 8, reverses = 2)
        val updated = requireNotNull(reviseUsageQuantity(listOf(original, later, reversal), 4, 8))
        assertEquals(listOf(6L, 3L, 6L), updated.map(Usage::result))
        assertEquals(2L, updated.last().reverses)
        assertNull(reviseUsageQuantity(listOf(later, reversal), 2, 8))
    }
}
