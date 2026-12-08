package io.github.cainiao47.bucang

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private val idPattern = Regex("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}")
private val backupSnapshotLock = Mutex()
private const val BACKUP_FORMAT = 7
private const val MAX_BACKUP_PHOTOS = 20_000
private const val MANIFEST_LIMIT = 16L * 1024 * 1024
private const val BACKUP_LIMIT = 512L * 1024 * 1024

private fun fileHash(file: File): String {
    val hash = MessageDigest.getInstance("SHA-256")
    DigestInputStream(file.inputStream(), hash).use { input ->
        val buffer = ByteArray(32768)
        while (input.read(buffer) != -1) Unit
    }
    return hash.digest().joinToString("") { "%02x".format(it) }
}

internal class PreparedBackup(
    val directory: File,
    val fabrics: List<Fabric>,
    val events: List<Usage>,
    val prefs: JSONObject,
    val photoCount: Int,
    val created: Long,
) : AutoCloseable {
    override fun close() { directory.deleteRecursively() }
}

internal class InventoryBackup(private val context: Context, private val model: InventoryModel) {
    private val dao get() = model.dao

    suspend fun write(output: OutputStream): Unit = withContext(Dispatchers.IO) {
        backupSnapshotLock.withLock { writeSnapshot(output) }
    }

    suspend fun emptyRecycleBin(): Int = withContext(Dispatchers.IO) {
        backupSnapshotLock.withLock {
            withContext(NonCancellable) {
                val (count, unusedPhotos) = model.db.withTransaction {
                    val candidates = backupPhotoIds(dao.recycledFabrics(), dao.recycledEvents())
                    val deleted = dao.purgeRecycleBin()
                    deleted to if (candidates.isEmpty()) emptySet()
                        else candidates - backupPhotoIds(dao.allFabrics(), dao.allEvents())
                }
                unusedPhotos.filter(idPattern::matches).forEach { model.photo(it).delete() }
                count
            }
        }
    }

    private suspend fun writeSnapshot(output: OutputStream): Set<String> {
        val (fabrics, events) = model.db.withTransaction { dao.allFabrics() to dao.allEvents() }
        val ids = backupPhotoIds(fabrics, events)
        require(ids.size <= MAX_BACKUP_PHOTOS) { "备份最多可包含 20,000 张照片" }
        val prefs = model.prefs()
        val photos = JSONObject()
        var total = 0L
        ZipOutputStream(output).use { zip ->
            for (id in ids) {
                require(idPattern.matches(id))
                val file = model.photo(id)
                require(file.isFile) { "库存中有缺失照片" }
                total += file.length()
                require(total <= BACKUP_LIMIT - MANIFEST_LIMIT)
                photos.put(id, fileHash(file))
                zip.putNextEntry(ZipEntry("photos/$id"))
                file.inputStream().use { it.copyLimited(zip, PHOTO_LIMIT) }
                zip.closeEntry()
            }
            val data = JSONObject()
                .put("format", BACKUP_FORMAT).put("created", System.currentTimeMillis())
                .put("fabrics", JSONArray(fabrics.map { it.encode() }))
                .put("events", JSONArray(events.map { it.encode() }))
                .put("settings", prefs).put("photos", photos)
                .toString().toByteArray(Charsets.UTF_8)
            require(data.size.toLong() <= MANIFEST_LIMIT)
            zip.putNextEntry(ZipEntry("inventory.json"))
            zip.write(data)
            zip.closeEntry()
        }
        return ids
    }

    suspend fun read(open: () -> InputStream): PreparedBackup {
        val stage = File(context.cacheDir, "restore-${UUID.randomUUID()}")
        return try {
            withContext(Dispatchers.IO) { open().use { readSnapshot(it, stage) } }
        } catch (failure: Exception) {
            withContext(NonCancellable + Dispatchers.IO) { stage.deleteRecursively() }
            throw failure
        }
    }

    private fun readSnapshot(input: InputStream, stage: File): PreparedBackup {
        check(stage.mkdir())
        var total = 0L
        val seen = mutableSetOf<String>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                val manifest = name == "inventory.json"
                val id = name.removePrefix("photos/")
                require(!entry.isDirectory && (manifest || (name.startsWith("photos/") && idPattern.matches(id))))
                require(seen.add(name) && seen.size <= MAX_BACKUP_PHOTOS + 1)
                val target = File(stage, if (manifest) name else id)
                target.outputStream().use {
                    zip.copyLimited(it, minOf(BACKUP_LIMIT - total, if (manifest) MANIFEST_LIMIT else PHOTO_LIMIT))
                }
                total += target.length()
                zip.closeEntry()
            }
        }
        val json = JSONObject(File(stage, "inventory.json").readText())
        val format = json.getInt("format")
        require(format in 4..BACKUP_FORMAT) { "备份格式版本不受支持" }
        val fabrics = json.getJSONArray("fabrics").objects().map { it.fabric() }
        val events = json.getJSONArray("events").objects().map { it.usage() }
        require(format != 4 || events.none { it.photoId != null })
        require(format >= 7 || events.none { it.operation == "SPLIT" && it.relatedId == null })
        val fabricsById = fabrics.associateBy(Fabric::id)
        val eventsById = events.associateBy { it.id }
        require(fabricsById.size == fabrics.size && eventsById.size == events.size)
        require(fabrics.all { it.sourceId == null || (it.sourceId in fabricsById && it.sourceId < it.id) })
        val reversalIds = events.mapNotNull(Usage::reverses)
        require(reversalIds.size == reversalIds.toSet().size)
        require(events.all { event ->
            event.fabricId in fabricsById && event.isConsistent(eventsById) &&
                (event.relatedId == null || fabricsById[event.relatedId]?.sourceId == event.fabricId)
        })
        val expected = backupPhotoIds(fabrics, events)
        val hashes = json.getJSONObject("photos")
        require(expected == hashes.keys().asSequence().toSet())
        require(seen == expected.mapTo(mutableSetOf("inventory.json")) { "photos/$it" })
        for (id in expected) {
            require(idPattern.matches(id) && hashes.getString(id) == fileHash(File(stage, id))) {
                "照片校验失败"
            }
        }
        return PreparedBackup(stage, fabrics, events, json.getJSONObject("settings"), expected.size, json.getLong("created"))
    }

    suspend fun apply(data: PreparedBackup) = withContext(Dispatchers.IO) {
        backupSnapshotLock.withLock {
            withContext(NonCancellable) { restoreSnapshot(data) }
        }
    }

    private suspend fun restoreSnapshot(data: PreparedBackup) {
        val rollback = File(context.filesDir, "before-restore.zip")
        val pending = File(context.filesDir, "before-restore.tmp")
        val previousPhotos = try {
            val photos = pending.outputStream().use { writeSnapshot(it) }
            check(pending.renameTo(rollback)) { "无法保存恢复前备份" }
            photos
        } finally { pending.delete() }

        val replacements = mutableMapOf<String, String>()
        try {
            for (id in backupPhotoIds(data.fabrics, data.events)) {
                val newId = UUID.randomUUID().toString()
                replacements[id] = newId
                File(data.directory, id).copyTo(model.photo(newId))
            }
            model.db.withTransaction {
                dao.clearEvents()
                dao.clearFabrics()
                dao.insertAll(data.fabrics.map { fabric ->
                    fabric.copy(photos = fabric.photoIds.joinToString(",") { replacements.getValue(it) })
                })
                dao.restoreEvents(data.events.map { event ->
                    event.copy(photoId = event.photoId?.let(replacements::getValue))
                })
            }
        } catch (e: Exception) {
            replacements.values.forEach { model.photo(it).delete() }
            throw e
        }
        model.replacePrefs(data.prefs)
        // The rollback ZIP already contains these files. The new rows use fresh IDs.
        previousPhotos.forEach { model.photo(it).delete() }
    }
}

private fun backupPhotoIds(fabrics: List<Fabric>, events: List<Usage>): Set<String> =
    fabrics.flatMap { it.photoIds }.toSet() + events.mapNotNull(Usage::photoId)

private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
private fun JSONObject.optional(name: String) = if (isNull(name)) null else getLong(name)
private fun JSONObject.putNullable(name: String, value: Long?): JSONObject = put(name, value ?: JSONObject.NULL)

private fun Fabric.encode() = JSONObject().put("id", id).put("name", name)
    .put("category", category).put("type", type).put("location", location).put("aliases", aliases)
    .put("unit", unit).putNullable("remaining", remaining).put("dimensions", dimensions)
    .put("notes", notes).put("photos", photos).putNullable("lowStockAt", lowStockAt)
    .put("archived", archived)
    .putNullable("widthMm", widthMm).putNullable("lengthMm", lengthMm)
    .put("tags", tags).put("trashed", trashed).putNullable("sourceId", sourceId).put("origin", origin)

private fun JSONObject.fabric() = Fabric(getLong("id"), getString("name"), getString("category"),
    getString("type"), getString("location"), getString("aliases"), getString("unit"),
    optional("remaining"), getString("dimensions"), getString("notes"), getString("photos"),
    optional("lowStockAt"), optBoolean("archived", false), optional("widthMm"), optional("lengthMm"),
    optString("tags"), optBoolean("trashed"), optional("sourceId"), getString("origin")).also {
    require(it.id > 0 && it.name.isNotBlank() && it.origin in fabricOrigins && validCategory(it.category) &&
        it.unit in Measure.entries.map(Measure::name) && (it.remaining ?: 0) >= 0 &&
        (it.lowStockAt == null || it.lowStockAt > 0) && it.photoIds.all(idPattern::matches) &&
        (it.widthMm ?: 1) > 0 && (it.lengthMm ?: 1) > 0 &&
        (it.measure != Measure.AREA || validRectangle(it.lengthMm, it.widthMm, it.remaining)))
}

private fun Usage.encode() = JSONObject().put("id", id).put("fabricId", fabricId)
    .put("quantity", quantity).putNullable("previous", previous).put("createdAt", createdAt)
    .put("operation", operation).putNullable("after", after).putNullable("reverses", reverses)
    .put("note", note).putNullable("relatedId", relatedId).put("photoId", photoId ?: JSONObject.NULL)

private fun JSONObject.usage() = Usage(getLong("id"), getLong("fabricId"), getLong("quantity"),
    optional("previous"), getLong("createdAt"), getString("operation"), optional("after"),
    optional("reverses"), optString("note"), optional("relatedId"),
    if (isNull("photoId")) null else getString("photoId")).also {
    require(it.id > 0 && (it.previous ?: 0) >= 0 && (it.after ?: 0) >= 0 &&
        it.operation in setOf("USE", "ADD", "COUNT", "UNDO", "SPLIT") &&
        (it.relatedId == null || it.operation == "SPLIT") &&
        (it.photoId == null || (it.operation == "USE" && idPattern.matches(it.photoId))))
}

private fun Usage.isConsistent(events: Map<Long, Usage>): Boolean = when (operation) {
    "USE" -> previous != null && quantity in 1L..previous &&
        (after == null || after == previous - quantity) && reverses == null
    "SPLIT" -> previous != null && quantity in 1L..previous && after == previous - quantity && reverses == null
    "COUNT" -> quantity >= 0 && after == quantity && reverses == null
    "ADD", "UNDO" -> {
        val starts = previous
        val amountValid = starts != null && quantity in 1L..(Long.MAX_VALUE - starts) && after == starts + quantity
        if (operation == "ADD") amountValid && reverses == null else {
            val used = reverses?.let(events::get)
            amountValid && used != null && used.operation == "USE" && used.fabricId == fabricId &&
                used.id < id && used.quantity == quantity && used.result == starts
        }
    }
    else -> false
}
