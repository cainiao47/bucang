package io.github.cainiao47.bucang

enum class UsageEditResult { Saved, Unavailable, InvalidBalance }

/** Recalculate from the modified use forward, keeping later operations and their quantities. */
internal fun reviseUsageQuantity(history: List<Usage>, amount: Long, currentBalance: Long?): List<Usage>? {
    val selected = history.firstOrNull()?.takeIf { it.operation == "USE" } ?: return null
    if (history.any { it.reverses == selected.id } || history.last().result != currentBalance) return null
    var previous = selected.previous
    var balance = selected.previous
    return history.mapIndexed { index, row ->
        // A gap in the original ledger makes replay unsafe.
        if (row.previous != previous) return null
        val quantity = if (index == 0) amount else row.quantity
        val result = adjustedBalance(balance, quantity, when (row.operation) {
            "SPLIT" -> "USE"
            "UNDO" -> "ADD"
            else -> row.operation
        }) ?: return null
        val updated = row.copy(quantity = quantity, previous = balance, after = result)
        previous = row.result
        balance = result
        updated
    }
}
