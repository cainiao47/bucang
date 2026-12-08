package io.github.cainiao47.bucang

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import kotlinx.coroutines.Dispatchers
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
    internal val db = Room.databaseBuilder(app, InventoryDatabase::class.java, "inventory.db")
        .addMigrations(upgradeInventory, addArchiveAndThreshold, addInventoryDetails).build()
    val dao = db.inventory()
    val inventory = dao.observe().stateIn(viewModelScope, SharingStarted.Lazily, null)
    private val preferences = app.getSharedPreferences("preferences", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(JSONObject(preferences.getString("values", "{}") ?: "{}"))
    val settings = state.asStateFlow()
    internal val catalogBackground = CatalogBackgroundStore(app)
    internal val photos = File(app.filesDir, "photos").apply { mkdirs() }
    private val camera = File(app.cacheDir, "camera").apply { mkdirs() }
    internal val backup = InventoryBackup(app, this)
    internal val dav = DavClient(app)

    fun prefs(): JSONObject = JSONObject(state.value.toString())

    fun replacePrefs(value: JSONObject) {
        preferences.edit().putString("values", value.toString()).apply()
        state.value = value
    }

    fun preference(name: String, value: Any) = replacePrefs(prefs().put(name, value))

    fun cameraFile(name: String? = null): File = File(camera, name ?: "${UUID.randomUUID()}.jpg")
    fun photo(id: String): File = File(photos, id)

    suspend fun importPhoto(uri: Uri): String = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val file = photo(id)
        try {
            val input = requireNotNull(app.contentResolver.openInputStream(uri)) { "无法读取照片" }
            input.use { source -> file.outputStream().use { source.copyLimited(it, PHOTO_LIMIT) } }
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(file.path, bounds)
            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法识别照片格式" }
            id
        } catch (failure: Exception) {
            file.delete()
            throw failure
        }
    }
}
