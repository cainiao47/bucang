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
    val widthMm: Long? = null,
    val lengthMm: Long? = null,
    @ColumnInfo(defaultValue = "''") val tags: String = "",
    @ColumnInfo(defaultValue = "0") val trashed: Boolean = false,
    val sourceId: Long? = null,
) {
    val measure: Measure get() = Measure.valueOf(unit)
    val balance: String get() = remaining?.let { "${measure.format(it)} ${measure.label}" } ?: "待测量"
    val photoIds: List<String> get() = photos.split(',').filter { it.isNotEmpty() }
    val isLowStock: Boolean get() = remaining?.let { stock -> lowStockAt?.let { stock in 1L..it } } == true

    fun fitsDimensions(minWidth: Long?, minLength: Long?): Boolean {
        if (minWidth == null && minLength == null) return true
        val stock = remaining ?: return false
        val length = if (measure == Measure.METRE) stock else lengthMm
        return stock > 0 && (minWidth == null || (widthMm ?: 0) >= minWidth) &&
            (minLength == null || (length ?: 0) >= minLength)
    }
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
    @ColumnInfo(defaultValue = "''") val note: String = "",
    val relatedId: Long? = null,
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
    @Query("""UPDATE Fabric SET remaining = :value,
        lengthMm = CASE WHEN unit = 'AREA' AND remaining IS NOT :value THEN NULL ELSE lengthMm END,
        widthMm = CASE WHEN unit = 'AREA' AND remaining IS NOT :value THEN NULL ELSE widthMm END
        WHERE id = :id""")
    protected abstract suspend fun setBalance(id: Long, value: Long)

    @Query("UPDATE Fabric SET trashed = :trashed WHERE id = :id")
    abstract suspend fun setTrashed(id: Long, trashed: Boolean): Int

    @Query("UPDATE Fabric SET archived = :archived WHERE id = :id AND trashed = 0")
    abstract suspend fun setArchived(id: Long, archived: Boolean): Int

    @Query("UPDATE Fabric SET archived = :archived WHERE id IN (:ids) AND archived != :archived AND trashed = 0")
    protected abstract suspend fun updateArchiveBatch(ids: List<Long>, archived: Boolean): Int

    @Query("UPDATE Fabric SET location = :location WHERE id IN (:ids) AND location != :location AND trashed = 0")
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
            val current = requireNotNull(find(fabric.id)?.takeUnless(Fabric::trashed))
            check(current.unit != Measure.AREA.name || current.remaining == fabric.remaining ||
                (current.widthMm == fabric.widthMm && current.lengthMm == fabric.lengthMm))
            update(fabric.copy(unit = current.unit, remaining = current.remaining, archived = current.archived,
                sourceId = current.sourceId))
        }
    }

    @Transaction
    open suspend fun adjust(id: Long, amount: Long, operation: String, note: String = ""): Long? {
        val fabric = find(id)?.takeUnless { it.archived || it.trashed } ?: return null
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
            createdAt = System.currentTimeMillis(), operation = operation, after = next, note = note.trim().take(500)))
    }

    @Transaction
    open suspend fun split(id: Long, amount: Long, name: String, widthMm: Long?, lengthMm: Long?, asArea: Boolean): Long? {
        val source = find(id)?.takeUnless { it.trashed || it.archived } ?: return null
        val before = source.remaining ?: return null
        if (amount !in 1L..before || name.isBlank()) return null
        val unit = if (asArea && source.measure == Measure.METRE) Measure.AREA else source.measure
        val width = if (asArea) source.widthMm else widthMm
        val length = if (asArea) amount else lengthMm
        if (source.measure == Measure.METRE && source.widthMm != null && width != null && width > source.widthMm) return null
        val balance = if (asArea) {
            if (source.measure != Measure.METRE) return null
            rectangleArea(length, width) ?: return null
        } else amount
        if (unit == Measure.AREA && !validRectangle(length, width, balance)) return null
        val child = add(source.copy(id = 0, name = name.trim(), unit = unit.name, remaining = balance,
            widthMm = width, lengthMm = length, sourceId = source.id, lowStockAt = null, dimensions = ""))
        setBalance(id, before - amount)
        record(Usage(fabricId = id, quantity = amount, previous = before, createdAt = System.currentTimeMillis(),
            operation = "SPLIT", after = before - amount, relatedId = child))
        return child
    }

    @Transaction
    open suspend fun undo(id: Long): Boolean {
        val used = event(id) ?: return false
        if (used.operation != "USE" || latestEvent(used.fabricId) != id || reversals(id) != 0) return false
        val before = find(used.fabricId)?.takeUnless { it.archived || it.trashed }?.remaining ?: return false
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

@Database(entities = [Fabric::class, Usage::class], version = 4)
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

val addInventoryDetails = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Fabric ADD COLUMN widthMm INTEGER")
        db.execSQL("ALTER TABLE Fabric ADD COLUMN lengthMm INTEGER")
        db.execSQL("ALTER TABLE Fabric ADD COLUMN tags TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE Fabric ADD COLUMN trashed INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE Fabric ADD COLUMN sourceId INTEGER")
        db.execSQL("ALTER TABLE Usage ADD COLUMN note TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE Usage ADD COLUMN relatedId INTEGER")
    }
}
