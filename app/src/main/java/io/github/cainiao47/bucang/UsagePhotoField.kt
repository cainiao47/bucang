package io.github.cainiao47.bucang

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UsagePhotoField(
    model: InventoryModel, draft: String?, existing: String?, enabled: Boolean,
    busy: (Boolean) -> Unit, changed: (String) -> Unit, remove: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var pendingCamera by rememberSaveable { mutableStateOf<String?>(null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    fun importImage(uri: Uri, cleanup: () -> Unit = {}) {
        importing = true
        busy(true)
        error = null
        scope.launch {
            try {
                val newDraft = model.importUsageDraft(uri)
                draft?.let { model.usageDraft(it).delete() }
                changed(newDraft)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                error = "无法读取照片，请选择小于 32 MB 的图片。"
            } finally {
                cleanup()
                importing = false
                busy(false)
            }
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) importImage(uri)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val file = pendingCamera?.let(model::cameraFile)
        pendingCamera = null
        if (captured && file != null) importImage(Uri.fromFile(file)) { file.delete() }
        else file?.delete()
    }

    val image = draft?.let(model::usageDraft) ?: existing?.let(model::photo)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center) {
        if (image != null) AsyncImage(image, contentDescription = "用布照片", contentScale = ContentScale.Crop,
            modifier = Modifier.size(48.dp).clip(catalogShape).align(Alignment.CenterVertically))
        Box {
            TextButton(enabled = enabled && !importing, onClick = { menu = true }) {
                Text(if (image == null) "添加照片（选填）" else "更换照片")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("现在拍摄") }, onClick = {
                    menu = false
                    val file = model.cameraFile()
                    try {
                        pendingCamera = file.name
                        camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
                    } catch (_: Exception) {
                        pendingCamera = null
                        file.delete()
                        error = "没有可用的相机应用，请从相册选择。"
                    }
                })
                DropdownMenuItem(text = { Text("从手机相册选择") }, onClick = {
                    menu = false
                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                })
            }
        }
        if (image != null) TextButton(enabled = enabled && !importing, onClick = remove) { Text("移除") }
    }
    if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
}
