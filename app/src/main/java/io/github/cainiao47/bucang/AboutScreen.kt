package io.github.cainiao47.bucang

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

private const val projectUrl = "https://github.com/cainiao47/bucang"

@Composable
internal fun AboutScreen(back: () -> Unit) {
    BackHandler(onBack = back)
    val urls = LocalUriHandler.current
    var linkFailed by rememberSaveable { mutableStateOf(false) }
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = { CatalogTopBar("关于应用", back) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedCard(Modifier.fillMaxWidth(), shape = catalogShape) {
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Surface(Modifier.size(64.dp), shape = catalogShape, color = colorResource(R.color.bucang_icon_background)) {
                            Image(painterResource(R.drawable.bucang_icon_foreground), contentDescription = null)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("布仓", style = MaterialTheme.typography.titleLarge)
                            Text("版本 ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                OutlinedCard(Modifier.fillMaxWidth(), shape = catalogShape) {
                    ListItem(headlineContent = { Text("作者") },
                        supportingContent = { Text("喔喔黄油（cainiao47）") })
                    HorizontalDivider()
                    ListItem(headlineContent = { Text("GitHub 项目") },
                        supportingContent = { Text(projectUrl) })
                    TextButton(onClick = { linkFailed = runCatching { urls.openUri(projectUrl) }.isFailure },
                        modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)) { Text("打开 GitHub") }
                    if (linkFailed) Text("无法打开浏览器。", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
