package io.github.cainiao47.bucang

import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val catalogShape = RoundedCornerShape(12.dp)
internal val catalogCardShape = RoundedCornerShape(17.dp)

internal fun Modifier.catalogCardShadow(depth: Dp) = shadow(depth, shape = catalogCardShape, clip = false)

internal fun ColorScheme.catalogCardColor(selected: Boolean = false) = when {
    selected -> secondaryContainer
    background.luminance() < 0.25f -> surfaceContainerHigh
    else -> surface
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CatalogTopBar(title: String, back: () -> Unit, backEnabled: Boolean = true) {
    Column {
        TopAppBar(title = { Text(title, fontWeight = FontWeight.SemiBold) }, navigationIcon = {
            IconButton(onClick = back, enabled = backEnabled) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
        }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow))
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
internal fun CatalogSearch(value: String, change: (String) -> Unit, modifier: Modifier, motion: Boolean) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(17.dp)
    var focused by remember { mutableStateOf(false) }
    val emphasis by animateFloatAsState(if (focused) 0.64f else 0f,
        tween(if (motion) 150 else 0), label = "searchFocus")
    TextField(value, change, modifier.onFocusChanged { focused = it.isFocused }
        .border(1.dp, colors.primary.copy(alpha = emphasis), shape),
        placeholder = { Text("搜索布料、型号或位置") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = "搜索") },
        shape = shape, singleLine = true,
        colors = TextFieldDefaults.colors(focusedContainerColor = colors.surfaceContainer,
            unfocusedContainerColor = colors.surfaceContainer, focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent))
}

@Composable
internal fun CatalogFilterButton(count: Int, modifier: Modifier, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    FilledTonalButton(onClick = open, modifier = modifier, shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = if (count > 0) colors.primaryContainer else colors.surfaceContainer,
            contentColor = if (count > 0) colors.onPrimaryContainer else colors.onSurface)) {
        CatalogIcon(R.drawable.ic_filter, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(if (count > 0) "筛选 · $count" else "筛选")
    }
}

@Composable
internal fun CatalogFilterToken(label: String, clear: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = clear, shape = RoundedCornerShape(12.dp), color = colors.secondaryContainer,
        contentColor = colors.onSecondaryContainer,
        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "移除筛选 $label" }) {
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text("×", style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
internal fun CatalogViewSwitch(grid: Boolean, motion: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val offset by animateDpAsState(if (grid) 48.dp else 0.dp, tween(if (motion) 200 else 0),
        label = "viewSelection")
    Surface(shape = RoundedCornerShape(15.dp), color = colors.surfaceContainer) {
        Box {
            Surface(Modifier.offset(x = offset).padding(3.dp).size(42.dp), shape = RoundedCornerShape(12.dp),
                color = colors.primaryContainer) { }
            Row(Modifier.selectableGroup()) {
                for (asGrid in listOf(false, true)) {
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(15.dp))
                        .selectable(selected = grid == asGrid, role = Role.RadioButton, onClick = { onChange(asGrid) }),
                        contentAlignment = Alignment.Center) {
                        CompositionLocalProvider(LocalContentColor provides
                            if (grid == asGrid) colors.onPrimaryContainer else colors.onSurfaceVariant) {
                            CatalogIcon(if (asGrid) R.drawable.ic_grid else R.drawable.ic_list,
                                if (asGrid) "方块视图" else "横条视图", Modifier.size(21.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CatalogFieldChoice(
    label: String, options: List<String>, chosen: String, addLabel: String = "", add: (() -> Unit)? = null,
    select: (String) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        FilledTonalButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = catalogShape, colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(12.dp))
            Text(chosen.ifBlank { "未选" }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.ArrowDropDown, contentDescription = null, Modifier.size(20.dp))
        }
        DropdownMenu(menu, onDismissRequest = { menu = false }) {
            if (add != null) {
                DropdownMenuItem(text = { Text(addLabel) }, onClick = { menu = false; add() })
                HorizontalDivider()
            }
            for (option in options) DropdownMenuItem(text = { Text(option.ifBlank { "未选" }) }, onClick = {
                select(option)
                menu = false
            })
        }
    }
}

@Composable
internal fun CatalogFabricCard(model: InventoryModel, fabric: Fabric, grid: Boolean, selecting: Boolean,
                               selected: Boolean, motion: Boolean, modifier: Modifier, open: () -> Unit, use: () -> Unit,
                               more: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (motion && pressed) 0.985f else 1f,
        tween(if (motion) 130 else 0), label = "cardPress")
    val dark = colors.background.luminance() < 0.25f
    val normalDepth = if (dark) 2.dp else 4.dp
    val depth by animateDpAsState(if (motion && pressed) 1.dp else normalDepth,
        tween(if (motion) 130 else 0), label = "cardShadow")
    val supporting = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant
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
            val balance = if (fabric.remaining == 0L) "已用完" else fabric.balance
            Crossfade(balance, animationSpec = tween(if (motion) 155 else 0), label = "inventoryBalance") {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = supporting)
            }
            val details = listOf(fabric.location, fabric.origin, fabric.type.ifBlank { fabric.category })
                .filter(String::isNotBlank).joinToString(" · ")
            if (details.isNotEmpty()) Surface(color = colors.surfaceVariant, contentColor = colors.onSurfaceVariant,
                shape = RoundedCornerShape(5.dp)) {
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
    val sizing = if (motion) Modifier.animateContentSize(tween(200)) else Modifier
    // Draw the rounded shadow outside the size animation's content clipping layer.
    Surface(onClick = open, modifier = modifier.graphicsLayer { scaleX = scale; scaleY = scale }
        .catalogCardShadow(depth).then(sizing),
        interactionSource = interaction, shape = catalogCardShape,
        color = colors.catalogCardColor(selected),
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface) {
        if (grid) {
            Column(Modifier.fillMaxWidth().padding(9.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth()) {
                    thumb(Modifier.fillMaxWidth().aspectRatio(1f))
                    if (!selecting) Surface(Modifier.align(Alignment.TopEnd).padding(3.dp), shape = catalogShape,
                        color = colors.surface.copy(alpha = 0.94f)) { more() }
                }
                summary(Modifier.fillMaxWidth())
                if (canUse) TextButton(onClick = use) {
                    CatalogIcon(R.drawable.ic_scissors, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(action)
                }
            }
        } else Row(Modifier.fillMaxWidth().padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
            thumb(Modifier.size(80.dp))
            Spacer(Modifier.width(12.dp))
            summary(Modifier.weight(1f))
            if (canUse) TextButton(onClick = use, contentPadding = PaddingValues(4.dp), modifier = Modifier.width(52.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CatalogIcon(R.drawable.ic_scissors, modifier = Modifier.size(20.dp))
                    Text(action, style = MaterialTheme.typography.labelSmall)
                }
            }
            if (!selecting) more()
        }
    }
}
