package io.github.cainiao47.bucang

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val catalogShape = RoundedCornerShape(12.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CatalogTopBar(title: String, back: () -> Unit, backEnabled: Boolean = true) {
    Column {
        TopAppBar(title = { Text(title, fontWeight = FontWeight.SemiBold) }, navigationIcon = {
            IconButton(onClick = back, enabled = backEnabled) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
        }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
internal fun CatalogTitle() {
    val thread = MaterialTheme.colorScheme.primary
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Box(Modifier.size(width = 4.dp, height = 22.dp).drawWithCache {
            val width = size.width
            val height = size.height
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
            onDrawBehind {
                drawLine(thread, Offset(width / 2, 0f), Offset(width / 2, height),
                    strokeWidth = 2.dp.toPx(), pathEffect = dash)
            }
        })
        Text("布仓", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.6.sp)
    }
}

internal fun Modifier.photoStitches(color: Color) = drawWithCache {
    val inset = 2.dp.toPx()
    val stitch = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
    onDrawWithContent {
        drawContent()
        drawRoundRect(color, topLeft = Offset(inset, inset),
            size = Size(size.width - 2 * inset, size.height - 2 * inset),
            cornerRadius = CornerRadius(10.dp.toPx()), style = stitch)
    }
}

@Composable
internal fun CatalogIcon(@DrawableRes id: Int, description: String? = null, modifier: Modifier = Modifier) {
    Icon(painterResource(id), description, modifier)
}

@Composable
internal fun StitchAddButton(onClick: () -> Unit) {
    val thread = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.70f)
    FloatingActionButton(onClick = onClick, shape = CircleShape,
        containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp, pressedElevation = 3.dp)) {
        Box(Modifier.size(56.dp).drawWithCache {
            val stroke = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
            onDrawWithContent {
                drawCircle(thread, radius = size.minDimension / 2 - 5.dp.toPx(), style = stroke)
                drawContent()
            }
        }, contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Add, "新增布料", Modifier.size(28.dp))
        }
    }
}

@Composable
internal fun CatalogViewSwitch(grid: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(10.dp), color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)) {
        Row(Modifier.selectableGroup()) {
            for (asGrid in listOf(false, true)) {
                Box(Modifier.size(48.dp).background(if (grid == asGrid) colors.secondaryContainer else colors.surface)
                    .selectable(selected = grid == asGrid, role = Role.RadioButton, onClick = { onChange(asGrid) }),
                    contentAlignment = Alignment.Center) {
                    CatalogIcon(if (asGrid) R.drawable.ic_grid else R.drawable.ic_list,
                        if (asGrid) "方块视图" else "横条视图", Modifier.size(21.dp))
                }
            }
        }
    }
}

@Composable
internal fun CatalogFieldChoice(label: String, options: List<String>, chosen: String, select: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = catalogShape) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(12.dp))
            Text(chosen.ifBlank { "未选" }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.ArrowDropDown, contentDescription = null, Modifier.size(20.dp))
        }
        DropdownMenu(menu, onDismissRequest = { menu = false }) {
            for (option in options) DropdownMenuItem(text = { Text(option.ifBlank { "未选" }) }, onClick = {
                select(option)
                menu = false
            })
        }
    }
}

@Composable
internal fun CatalogFabricCard(model: InventoryModel, fabric: Fabric, grid: Boolean, selecting: Boolean,
                               selected: Boolean, modifier: Modifier, open: () -> Unit, use: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val thumb: @Composable (Modifier) -> Unit = { size ->
        val id = fabric.photoIds.firstOrNull()
        if (id != null) FabricImage(model, id, "布料封面", size.clip(RoundedCornerShape(9.dp)))
        else Box(size.clip(RoundedCornerShape(9.dp)).background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
            CatalogIcon(R.drawable.ic_photo, "无照片", Modifier.size(22.dp))
        }
    }
    val summary: @Composable (Modifier) -> Unit = { size ->
        Column(size, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(fabric.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (fabric.remaining == 0L) "已用完" else fabric.balance,
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            val details = listOf(fabric.location, fabric.type.ifBlank { fabric.category })
                .filter(String::isNotBlank).joinToString(" · ")
            if (details.isNotEmpty()) Surface(color = colors.surfaceVariant, shape = RoundedCornerShape(5.dp)) {
                Text(details, Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (fabric.isLowStock && !fabric.archived && !fabric.trashed) Text("低库存", color = colors.error, style = MaterialTheme.typography.labelSmall)
            if (fabric.trashed || fabric.archived) Text(if (fabric.trashed) "废纸篓" else "已归档", style = MaterialTheme.typography.labelSmall)
            if (selecting) Text(if (selected) "已选中" else "未选中", style = MaterialTheme.typography.labelSmall)
        }
    }
    val canUse = !selecting && !fabric.archived && !fabric.trashed && fabric.remaining != 0L
    val action = if (fabric.remaining == null) "补录" else "用布"
    OutlinedCard(onClick = open, modifier = modifier, shape = catalogShape,
        border = BorderStroke(1.dp, colors.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = if (selected) colors.secondaryContainer else colors.surface)) {
        if (grid) {
            Column(Modifier.fillMaxWidth().padding(9.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                thumb(Modifier.fillMaxWidth().aspectRatio(1f))
                summary(Modifier.fillMaxWidth())
                if (canUse) TextButton(onClick = use) {
                    CatalogIcon(R.drawable.ic_scissors, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(action)
                }
            }
        } else Row(Modifier.fillMaxWidth().padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
            thumb(Modifier.size(80.dp))
            val thread = colors.primary.copy(alpha = 0.55f)
            Spacer(Modifier.padding(horizontal = 6.dp).width(1.dp).height(66.dp).drawWithCache {
                val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
                onDrawBehind { drawLine(thread, Offset(size.width / 2, 0f),
                    Offset(size.width / 2, size.height), strokeWidth = 1.dp.toPx(), pathEffect = dash) }
            })
            summary(Modifier.weight(1f))
            if (canUse) TextButton(onClick = use, contentPadding = PaddingValues(4.dp), modifier = Modifier.width(52.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CatalogIcon(R.drawable.ic_scissors, modifier = Modifier.size(20.dp))
                    Text(action, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
