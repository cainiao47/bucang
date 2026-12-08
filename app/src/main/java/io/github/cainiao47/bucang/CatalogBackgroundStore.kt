package io.github.cainiao47.bucang

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.AtomicFile
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class CatalogBackgroundOptions(
    val hasImage: Boolean,
    val enabled: Boolean,
    val opacity: Int,
    val blur: Int,
    val revision: Long = 0,
    val vertical: Int = 50,
)

internal class CatalogBackgroundStore(private val context: Context) {
    private val file = File(context.filesDir, "catalog-background")
    private val image = AtomicFile(file)
    private val fileAccess = Mutex()
    private val preferences = context.getSharedPreferences("catalog-background", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(CatalogBackgroundOptions(
        hasImage = file.isFile || File(context.filesDir, "catalog-background.bak").isFile,
        enabled = preferences.getBoolean("enabled", true),
        opacity = preferences.getInt("opacity", 65).coerceIn(0, 100),
        blur = preferences.getInt("blur", 8).coerceIn(0, 36),
        vertical = preferences.getInt("vertical", 50).coerceIn(0, 100),
    ))
    val options = state.asStateFlow()

    fun setEnabled(value: Boolean) {
        preferences.edit().putBoolean("enabled", value).apply()
        state.value = state.value.copy(enabled = value)
    }

    fun setOpacity(value: Int) {
        val opacity = value.coerceIn(0, 100)
        preferences.edit().putInt("opacity", opacity).apply()
        state.value = state.value.copy(opacity = opacity)
    }

    fun setBlur(value: Int) {
        val blur = value.coerceIn(0, 36)
        preferences.edit().putInt("blur", blur).apply()
        state.value = state.value.copy(blur = blur)
    }

    fun setVertical(value: Int) {
        val position = value.coerceIn(0, 100)
        preferences.edit().putInt("vertical", position).apply()
        state.value = state.value.copy(vertical = position)
    }

    suspend fun choose(uri: Uri) = withContext(Dispatchers.IO) {
        val temporary = File.createTempFile("background-", ".image", context.cacheDir)
        try {
            val source = requireNotNull(context.contentResolver.openInputStream(uri))
            source.use { input -> temporary.outputStream().use { input.copyLimited(it, PHOTO_LIMIT) } }
            val request = ImageRequest.Builder(context).data(temporary).size(1600, 1600)
                .scale(Scale.FIT).allowHardware(false).build()
            val result = context.imageLoader.execute(request) as? SuccessResult
            val bitmap = (result?.drawable as? BitmapDrawable)?.bitmap
                ?: throw IOException("无法读取这张图片")
            val normalized = bitmap.limitedTo(1600)
            fileAccess.withLock {
                val target = image.startWrite()
                try {
                    val format = if (normalized.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                    check(normalized.compress(format, 91, target))
                    image.finishWrite(target)
                } catch (failure: Throwable) {
                    image.failWrite(target)
                    throw failure
                } finally {
                    if (normalized !== bitmap) normalized.recycle()
                }
                preferences.edit().putBoolean("enabled", true).apply()
                state.value = state.value.copy(hasImage = true, enabled = true, revision = state.value.revision + 1)
            }
        } finally {
            temporary.delete()
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        fileAccess.withLock {
            image.delete()
            check(!file.exists())
            state.value = state.value.copy(hasImage = false, revision = state.value.revision + 1)
        }
    }

    suspend fun load(): Bitmap? = withContext(Dispatchers.IO) {
        fileAccess.withLock {
            try { image.openRead().use { BitmapFactory.decodeStream(it) } }
            catch (_: IOException) { null }
        }
    }
}

private fun Bitmap.limitedTo(maxSide: Int): Bitmap {
    val scale = (maxSide.toFloat() / maxOf(width, height)).coerceAtMost(1f)
    if (scale == 1f) return this
    return Bitmap.createScaledBitmap(this, (width * scale).roundToInt().coerceAtLeast(1),
        (height * scale).roundToInt().coerceAtLeast(1), true)
}

internal fun blurBackground(bitmap: Bitmap, strength: Int): Bitmap {
    if (strength == 0) return bitmap
    val scaled = bitmap.limitedTo(520)
    val width = scaled.width
    val height = scaled.height
    val pixels = IntArray(width * height)
    val scratch = IntArray(pixels.size)
    scaled.getPixels(pixels, 0, width, 0, 0, width, height)
    if (scaled !== bitmap) scaled.recycle()
    val radius = (strength / 3f).roundToInt().coerceAtLeast(1)
    repeat(2) {
        blurPass(pixels, scratch, height, width, width, 1, radius)
        blurPass(scratch, pixels, width, height, 1, width, radius)
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}

private fun blurPass(input: IntArray, output: IntArray, lines: Int, length: Int,
                     lineStep: Int, pixelStep: Int, radius: Int) {
    val count = radius * 2 + 1
    for (line in 0 until lines) {
        val start = line * lineStep
        fun sample(index: Int) = input[start + index.coerceIn(0, length - 1) * pixelStep]
        var alpha = 0
        var red = 0
        var green = 0
        var blue = 0
        for (index in -radius..radius) {
            val pixel = sample(index)
            alpha += pixel ushr 24
            red += (pixel shr 16) and 255
            green += (pixel shr 8) and 255
            blue += pixel and 255
        }
        for (index in 0 until length) {
            output[start + index * pixelStep] = ((alpha / count) shl 24) or ((red / count) shl 16) or
                ((green / count) shl 8) or (blue / count)
            val incoming = sample(index + radius + 1)
            val outgoing = sample(index - radius)
            alpha += (incoming ushr 24) - (outgoing ushr 24)
            red += ((incoming shr 16) and 255) - ((outgoing shr 16) and 255)
            green += ((incoming shr 8) and 255) - ((outgoing shr 8) and 255)
            blue += (incoming and 255) - (outgoing and 255)
        }
    }
}
