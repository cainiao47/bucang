package io.github.cainiao47.bucang

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

internal const val PHOTO_LIMIT = 32L * 1024 * 1024
private var inventoryDatabase: InventoryDatabase? = null

private val migration5To6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Usage ADD COLUMN photoId TEXT")
    }
}

@Synchronized
private fun database(app: Application): InventoryDatabase = inventoryDatabase ?: Room.databaseBuilder(
    app, InventoryDatabase::class.java, "inventory.db",
).addMigrations(migration5To6).fallbackToDestructiveMigrationFrom(1, 2, 3, 4).build().also { inventoryDatabase = it }

internal fun InputStream.copyLimited(output: OutputStream, max: Long) {
    var remaining = max
    val bytes = ByteArray(32768)
    while (true) {
        val size = read(bytes)
        if (size == -1) return
        require(size <= remaining) { "文件超过允许大小" }
        output.write(bytes, 0, size)
        remaining -= size
    }
}

class InventoryModel(private val app: Application) : AndroidViewModel(app) {
    internal val db = database(app)
    val dao = db.inventory()
    val inventory = dao.observe().stateIn(viewModelScope, SharingStarted.Lazily, null)
    private val preferences = app.getSharedPreferences("preferences", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(JSONObject(preferences.getString("values", "{}") ?: "{}"))
    val settings = state.asStateFlow()
    internal val catalogBackground = CatalogBackgroundStore(app)
    internal val photos = File(app.filesDir, "photos").apply { mkdirs() }
    private val camera = File(app.cacheDir, "camera").apply { mkdirs() }
    private val usageDrafts = File(app.cacheDir, "usage-drafts").apply { mkdirs() }
    internal val backup = InventoryBackup(app, this)
    internal val dav = DavClient(app)

    private var stagedBackup by mutableStateOf<PreparedBackup?>(null)
    internal var pendingBackup: PreparedBackup?
        get() = stagedBackup
        set(value) {
            stagedBackup?.takeIf { it !== value }?.close()
            stagedBackup = value
        }
    internal var restoringBackup by mutableStateOf(false)
        private set
    internal var restoreMessage by mutableStateOf<String?>(null)

    internal fun restorePendingBackup() {
        val data = stagedBackup ?: return
        if (restoringBackup) return
        stagedBackup = null
        restoringBackup = true
        viewModelScope.launch {
            try {
                backup.apply(data)
                restoreMessage = "库存已恢复"
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                restoreMessage = if (failure.message == "无法保存恢复前备份") failure.message
                    else "恢复失败。请检查存储空间后重试。"
            } finally {
                data.close()
                restoringBackup = false
            }
        }
    }

    override fun onCleared() {
        pendingBackup = null
        super.onCleared()
    }

    internal fun backupOnOpen() {
        val manager = AutoBackups(app)
        for (target in BackupTarget.entries) {
            if (manager.load(target).frequency != BackupFrequency.OnOpen) continue
            viewModelScope.launch {
                try { manager.run(target, this@InventoryModel, onOpen = true) }
                catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { /* A later opening can retry; settings show the failure. */ }
            }
        }
    }

    fun prefs(): JSONObject = JSONObject(preferences.getString("values", "{}") ?: "{}")

    fun replacePrefs(value: JSONObject) {
        preferences.edit().putString("values", value.toString()).apply()
        state.value = value
    }

    fun preference(name: String, value: Any) = replacePrefs(prefs().put(name, value))

    private val appearance = app.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    internal fun catalogDesign() = CatalogDesign.fromId(appearance.getString("ui-style", null))

    internal suspend fun saveCatalogDesign(design: CatalogDesign): Boolean = withContext(Dispatchers.IO) {
        appearance.edit().putString("ui-style", design.id).commit()
    }

    fun cameraFile(name: String? = null): File = File(camera, name ?: "${UUID.randomUUID()}.jpg")
    fun photo(id: String): File = File(photos, id)

    internal fun usageDraft(id: String) = File(usageDrafts, id)

    internal suspend fun adjustWithPhoto(
        fabric: Fabric, quantity: Long, operation: String, note: String, draftId: String?,
    ): Long? {
        if (draftId == null || operation != "USE") return dao.adjust(fabric.id, fabric.remaining, quantity, operation, note)
        return saveUsagePhoto(draftId, { it != null }) { id ->
            dao.adjust(fabric.id, fabric.remaining, quantity, operation, note, id)
        }
    }

    internal suspend fun editUsageWithPhoto(
        expected: Usage, amount: Long, note: String, draftId: String?, removePhoto: Boolean,
    ): UsageEditResult {
        if (draftId == null) return dao.editUsage(expected, amount, note, expected.photoId.takeUnless { removePhoto })
        return saveUsagePhoto(draftId, { it == UsageEditResult.Saved }) { id ->
            dao.editUsage(expected, amount, note, id)
        }
    }

    private suspend fun <T> saveUsagePhoto(draftId: String, successful: (T) -> Boolean, save: suspend (String) -> T): T =
        withContext(Dispatchers.IO + NonCancellable) {
            val imageId = UUID.randomUUID().toString()
            val draft = usageDraft(draftId)
            val image = photo(imageId)
            var saved = false
            try {
                draft.copyTo(image)
                save(imageId).also { saved = successful(it) }
            } finally {
                if (saved) draft.delete() else image.delete()
            }
        }

    suspend fun importPhoto(uri: Uri): String = importImage(uri, photos)

    internal suspend fun importUsageDraft(uri: Uri): String = importImage(uri, usageDrafts)

    private suspend fun importImage(uri: Uri, directory: File): String {
        val id = UUID.randomUUID().toString()
        val file = File(directory, id)
        return try {
            withContext(Dispatchers.IO) {
                check(directory.isDirectory || directory.mkdirs())
                val input = requireNotNull(app.contentResolver.openInputStream(uri)) { "无法读取照片" }
                input.use { source -> file.outputStream().use { source.copyLimited(it, PHOTO_LIMIT) } }
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(file.path, bounds)
                require(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法识别照片格式" }
                id
            }
        } catch (failure: Exception) {
            withContext(Dispatchers.IO + NonCancellable) { file.delete() }
            throw failure
        }
    }
}
