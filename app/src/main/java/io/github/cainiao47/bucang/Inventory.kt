package io.github.cainiao47.bucang

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity
data class Fabric(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: String,
    val type: String,
    val location: String,
    val aliases: String,
    val unit: String,
    val remaining: Long?,
) {
    val measure: Measure get() = Measure.valueOf(unit)
    val balance: String get() = remaining?.let { "${measure.format(it)} ${measure.label}" } ?: "待测量"
}

@Entity
data class Usage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fabricId: Long,
    val quantity: Long,
    val previous: Long,
    val createdAt: Long,
)

@Dao
abstract class InventoryDao {
    @Query("SELECT * FROM Fabric ORDER BY id DESC")
    abstract fun observe(): Flow<List<Fabric>>

    @Query("SELECT * FROM Usage WHERE fabricId = :id ORDER BY id DESC")
    abstract fun history(id: Long): Flow<List<Usage>>

    @Insert abstract suspend fun add(fabric: Fabric)
    @Insert protected abstract suspend fun record(usage: Usage)

    @Query("SELECT remaining FROM Fabric WHERE id = :id")
    protected abstract suspend fun balance(id: Long): Long?

    @Query("UPDATE Fabric SET remaining = :value WHERE id = :id")
    protected abstract suspend fun setBalance(id: Long, value: Long)

    @Transaction
    open suspend fun consume(id: Long, quantity: Long): Boolean {
        val previous = balance(id) ?: return false
        if (quantity <= 0 || quantity > previous) return false
        setBalance(id, previous - quantity)
        record(Usage(fabricId = id, quantity = quantity, previous = previous,
            createdAt = System.currentTimeMillis()))
        return true
    }
}

@Database(entities = [Fabric::class, Usage::class], version = 1)
abstract class InventoryDatabase : RoomDatabase() {
    abstract fun inventory(): InventoryDao
}
