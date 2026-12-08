package io.github.cainiao47.bucang

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    @ColumnInfo(defaultValue = "''") val dimensions: String = "",
    @ColumnInfo(defaultValue = "''") val notes: String = "",
    @ColumnInfo(defaultValue = "''") val photos: String = "",
    val lowStockAt: Long? = null,
    @ColumnInfo(defaultValue = "0") val archived: Boolean = false,
) {
    val measure: Measure get() = Measure.valueOf(unit)
    val balance: String get() = remaining?.let { "${measure.format(it)} ${measure.label}" } ?: "待测量"
    val photoIds: List<String> get() = photos.split(',').filter { it.isNotEmpty() }
    val isLowStock: Boolean get() = remaining?.let { stock -> lowStockAt?.let { stock in 1L..it } } == true
}

@Entity
data class Usage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fabricId: Long,
    val quantity: Long,
    val previous: Long?,
    val createdAt: Long,
    @ColumnInfo(defaultValue = "'USE'") val operation: String = "USE",
    val after: Long? = null,
    val reverses: Long? = null,
) {
    val result: Long? get() = if (operation == "USE") previous?.minus(quantity) else after
}

@Dao
abstract class InventoryDao {
    @Query("SELECT * FROM Fabric ORDER BY id DESC")
    abstract fun observe(): Flow<List<Fabric>>

    @Query("SELECT * FROM Usage WHERE fabricId = :id ORDER BY id DESC")
    abstract fun history(id: Long): Flow<List<Usage>>

    @Query("SELECT * FROM Fabric ORDER BY id") abstract suspend fun allFabrics(): List<Fabric>
    @Query("SELECT * FROM Usage ORDER BY id") abstract suspend fun allEvents(): List<Usage>
    @Query("SELECT * FROM Fabric WHERE id = :id") abstract suspend fun find(id: Long): Fabric?
    @Query("SELECT * FROM Usage WHERE id = :id") abstract suspend fun event(id: Long): Usage?
    @Query("SELECT COUNT(*) FROM Usage WHERE reverses = :id") abstract suspend fun reversals(id: Long): Int
    @Query("SELECT MAX(id) FROM Usage WHERE fabricId = :id") abstract suspend fun latestEvent(id: Long): Long?
    @Query("DELETE FROM Usage") abstract suspend fun clearEvents()
    @Query("DELETE FROM Fabric") abstract suspend fun clearFabrics()
    @Insert abstract suspend fun insertAll(fabrics: List<Fabric>)
    @Insert abstract suspend fun restoreEvents(events: List<Usage>)
    @Insert abstract suspend fun add(fabric: Fabric): Long
    @Insert abstract suspend fun record(usage: Usage): Long
    @Update abstract suspend fun update(fabric: Fabric)
    @Query("UPDATE Fabric SET remaining = :value WHERE id = :id")
    protected abstract suspend fun setBalance(id: Long, value: Long)

    @Query("UPDATE Fabric SET archived = :archived WHERE id = :id")
    abstract suspend fun setArchived(id: Long, archived: Boolean): Int

    @Query("UPDATE Fabric SET archived = :archived WHERE id IN (:ids) AND archived != :archived")
    protected abstract suspend fun updateArchiveBatch(ids: List<Long>, archived: Boolean): Int

    @Query("UPDATE Fabric SET location = :location WHERE id IN (:ids) AND location != :location")
    protected abstract suspend fun updateLocationBatch(ids: List<Long>, location: String): Int

    @Transaction
    open suspend fun archiveBatch(ids: List<Long>, archived: Boolean): Int =
        ids.distinct().chunked(900).sumOf { updateArchiveBatch(it, archived) }

    @Transaction
    open suspend fun moveBatch(ids: List<Long>, location: String): Int =
        ids.distinct().chunked(900).sumOf { updateLocationBatch(it, location) }

    @Transaction
    open suspend fun save(fabric: Fabric) {
        if (fabric.id == 0L) {
            add(fabric)
        } else {
            val current = requireNotNull(find(fabric.id))
            update(fabric.copy(unit = current.unit, remaining = current.remaining, archived = current.archived))
        }
    }

    @Transaction
    open suspend fun adjust(id: Long, amount: Long, operation: String): Long? {
        val fabric = find(id)?.takeUnless(Fabric::archived) ?: return null
        val before = fabric.remaining
        val next = when (operation) {
            "USE" -> if (before != null && amount in 1L..before) before - amount else return null
            "ADD" -> {
                val stock = before ?: return null
                if (amount <= 0 || amount > Long.MAX_VALUE - stock) return null
                stock + amount
            }
            "COUNT" -> if (amount >= 0) amount else return null
            else -> return null
        }
        setBalance(id, next)
        return record(Usage(fabricId = id, quantity = amount, previous = before,
            createdAt = System.currentTimeMillis(), operation = operation, after = next))
    }

    @Transaction
    open suspend fun undo(id: Long): Boolean {
        val used = event(id) ?: return false
        if (used.operation != "USE" || latestEvent(used.fabricId) != id || reversals(id) != 0) return false
        val before = find(used.fabricId)?.takeUnless(Fabric::archived)?.remaining ?: return false
        if (before != used.result || used.quantity > Long.MAX_VALUE - before) return false
        val next = before + used.quantity
        setBalance(used.fabricId, next)
        record(Usage(fabricId = used.fabricId, quantity = used.quantity, previous = before,
            createdAt = System.currentTimeMillis(), operation = "UNDO", after = next, reverses = used.id))
        return true
    }

    @Query("UPDATE Fabric SET type = :replacement WHERE category = :category AND type = :previous")
    abstract suspend fun renameType(category: String, previous: String, replacement: String)

    @Query("UPDATE Fabric SET location = :replacement WHERE location = :previous")
    abstract suspend fun renameLocation(previous: String, replacement: String)
}

@Database(entities = [Fabric::class, Usage::class], version = 3)
abstract class InventoryDatabase : RoomDatabase() {
    abstract fun inventory(): InventoryDao
}

val upgradeInventory = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Fabric ADD COLUMN dimensions TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE Fabric ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE Fabric ADD COLUMN photos TEXT NOT NULL DEFAULT ''")
        db.execSQL("CREATE TABLE Usage_new (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, fabricId INTEGER NOT NULL, quantity INTEGER NOT NULL, previous INTEGER, createdAt INTEGER NOT NULL, operation TEXT NOT NULL DEFAULT 'USE', after INTEGER, reverses INTEGER)")
        db.execSQL("INSERT INTO Usage_new (id, fabricId, quantity, previous, createdAt) SELECT id, fabricId, quantity, previous, createdAt FROM Usage")
        db.execSQL("DROP TABLE Usage")
        db.execSQL("ALTER TABLE Usage_new RENAME TO Usage")
    }
}

val addArchiveAndThreshold = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Fabric ADD COLUMN lowStockAt INTEGER")
        db.execSQL("ALTER TABLE Fabric ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
    }
}
