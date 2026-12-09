package io.github.cainiao47.bucang

import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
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

internal val catalogMotionEasing = FastOutSlowInEasing

private fun ColorScheme.softRecess(active: Boolean = false): Color =
    lerp(background, if (active) primaryContainer else onBackground, if (active) 0.30f else 0.035f)

@Composable
internal fun Modifier.recessedEdge(shape: Shape): Modifier = catalogContour(shape, inset = true)

@Composable
internal fun Modifier.catalogPress(pressed: Boolean, motion: Boolean, scale: Float): Modifier {
    val amount = animateFloatAsState(if (motion && pressed) scale else 1f,
        tween(if (!motion) 0 else if (pressed) 95 else 180, easing = catalogMotionEasing),
        label = "softButtonPress")
    return graphicsLayer { scaleX = amount.value; scaleY = amount.value }
}

@Composable
internal fun Modifier.softContour(shape: Shape): Modifier = catalogContour(shape, inset = false)

@Composable
private fun Modifier.catalogContour(shape: Shape, inset: Boolean): Modifier {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.25f
    val shade = (if (dark) Color.Black else colors.onBackground).copy(alpha = if (dark) 0.32f else 0.19f)
    val light = Color.White.copy(alpha = if (dark) 0.16f else 0.58f)
    val topLeft = if (inset) shade else light
    val bottomRight = if (inset) light else shade
    return drawWithCache {
        if (size.width <= 0f || size.height <= 0f) return@drawWithCache onDrawWithContent { drawContent() }
        val outline = shape.createOutline(size, layoutDirection, this)
        val clip = Path().apply { addOutline(outline) }
        // Keep the upper-left light direction consistent on both long controls and icon buttons.
        val x = 0.42f / size.width
        val y = 0.58f / size.height
        val magnitude = x * x + y * y
        val tone = Brush.linearGradient(
            0f to topLeft, 0.5f to topLeft.copy(alpha = 0.02f), 1f to bottomRight,
            start = Offset.Zero, end = Offset(x / magnitude, y / magnitude),
        )
        // The clip keeps only the inner half of each feathered outline.
        val reach = minOf((if (inset) 3.5.dp else 2.5.dp).toPx(), size.minDimension * 0.12f)
        val feather = listOf(1f to 0.10f, 0.75f to 0.13f, 0.52f to 0.19f, 0.30f to 0.23f, 0.14f to 0.24f)
            .map { (width, opacity) -> Stroke(2 * reach * width) to opacity }
        onDrawWithContent {
            drawContent()
            clipPath(clip) {
                for ((stroke, opacity) in feather) drawOutline(outline, tone, alpha = opacity, style = stroke)
            }
        }
    }
}

@Composable
internal fun Modifier.catalogRelief(depth: Dp, shape: Shape): Modifier =
    shadow(depth * 0.48f, shape, clip = false).softContour(shape)

@Composable
private fun SoftCatalogButton(
    onClick: () -> Unit, modifier: Modifier, motion: Boolean, radius: Dp,
    color: Color, foreground: Color, elevation: Dp = 3.dp, content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val design = LocalCatalogDesign.current
    val shape = RoundedCornerShape(radius)
    val duration = if (!motion) 0 else if (pressed) 95 else 180
    val depth = animateDpAsState(if (pressed) 1.dp else elevation,
        tween(duration, easing = catalogMotionEasing), label = "softButtonElevation")
    Surface(onClick = onClick, shape = shape, interactionSource = interaction, color = color,
        contentColor = foreground, modifier = modifier
            .catalogPress(pressed, motion, scale = if (design == CatalogDesign.Warm) 0.98f else 0.965f)
            .then(if (design == CatalogDesign.Soft) Modifier.catalogRelief(depth.value, shape) else Modifier)) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
internal fun SoftCatalogIconButton(motion: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    if (LocalCatalogDesign.current != CatalogDesign.Soft) {
        IconButton(onClick = onClick, content = content)
        return
    }
    SoftCatalogButton(onClick, Modifier.padding(vertical = 2.dp).size(48.dp), motion, 14.dp,
        lerp(colors.background, colors.surfaceContainer, 0.36f), colors.onBackground, content = content)
}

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
            Box(Modifier.padding(horizontal = 6.dp)) {
                if (backEnabled) SoftCatalogIconButton(LocalCatalogMotion.current, back) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                } else IconButton(onClick = back, enabled = false) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            }
        }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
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
internal fun StitchAddButton(motion: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val design = LocalCatalogDesign.current
    val dark = colors.background.luminance() < 0.25f
    val base = when (design) {
        CatalogDesign.Warm -> colors.primaryContainer
        CatalogDesign.Soft -> lerp(colors.background, colors.primaryContainer, if (dark) 0.46f else 0.40f)
    }
    val ink = when (design) {
        CatalogDesign.Warm -> colors.onPrimaryContainer
        CatalogDesign.Soft -> colors.onBackground
    }
    val thread = ink.copy(alpha = 0.42f)
    val radius = if (design == CatalogDesign.Warm) 18.dp else 28.dp
    SoftCatalogButton(onClick, Modifier.padding(3.dp).size(56.dp), motion, radius,
        base, ink, elevation = 5.dp) {
        Box(Modifier.size(56.dp).drawWithCache {
            val stroke = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
            onDrawWithContent {
                val inset = 5.dp.toPx()
                drawRoundRect(thread, Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset),
                    CornerRadius(radius.toPx() - inset), style = stroke)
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
    val design = LocalCatalogDesign.current
    val shape = RoundedCornerShape(17.dp)
    var focused by remember { mutableStateOf(false) }
    val emphasis by animateFloatAsState(if (focused) 0.64f else 0f,
        tween(if (motion) 150 else 0), label = "searchFocus")
    TextField(value, change, modifier.onFocusChanged { focused = it.isFocused }
        .border(1.dp, colors.primary.copy(alpha = emphasis), shape)
        .clip(shape).then(if (design == CatalogDesign.Soft)
            Modifier.recessedEdge(shape) else Modifier),
        placeholder = { Text("搜索布料、型号或位置") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = "搜索") },
        shape = shape, singleLine = true,
        colors = TextFieldDefaults.colors(focusedContainerColor = if (design == CatalogDesign.Soft) colors.softRecess() else colors.surfaceContainer,
            unfocusedContainerColor = if (design == CatalogDesign.Soft) colors.softRecess() else colors.surfaceContainer,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent))
}

@Composable
internal fun CatalogFilterButton(count: Int, modifier: Modifier, motion: Boolean, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val design = LocalCatalogDesign.current
    SoftCatalogButton(open, modifier.heightIn(min = 48.dp), motion, 14.dp,
        if (count > 0 || design == CatalogDesign.Warm) colors.primaryContainer else lerp(colors.background, colors.surfaceContainer, 0.36f),
        if (count > 0 || design == CatalogDesign.Warm) colors.onPrimaryContainer else colors.onBackground) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            CatalogIcon(R.drawable.ic_filter, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (count > 0) "筛选 · $count" else "筛选")
        }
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
internal fun CatalogViewSwitch(grid: Boolean, motion: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val design = LocalCatalogDesign.current
    val shape = RoundedCornerShape(24.dp)
    BoxWithConstraints(modifier.height(48.dp).clip(shape)
        .background(colors.background)
        .border(1.dp, colors.outlineVariant.copy(alpha = 0.48f), shape)) {
        val half = maxWidth / 2
        val offset = animateDpAsState(if (grid) half else 0.dp,
            tween(if (motion) 220 else 0, easing = catalogMotionEasing), label = "viewSelection")
        Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(offset.value.roundToPx(), 0) }
            .width(half).fillMaxHeight()
            .clip(shape).background(if (design == CatalogDesign.Soft) colors.softRecess(active = true) else colors.primaryContainer)
            .then(if (design == CatalogDesign.Soft)
                Modifier.recessedEdge(shape) else Modifier))
        Row(Modifier.fillMaxWidth().selectableGroup()) {
                for (asGrid in listOf(false, true)) {
                    Box(Modifier.weight(1f).fillMaxHeight().clip(shape)
                        .selectable(selected = grid == asGrid, role = Role.RadioButton, onClick = {
                            if (grid != asGrid) onChange(asGrid)
                        }),
                        contentAlignment = Alignment.Center) {
                        CompositionLocalProvider(LocalContentColor provides
                            if (grid != asGrid) colors.onSurfaceVariant
                            else if (design == CatalogDesign.Soft) colors.onBackground else colors.onPrimaryContainer) {
                            CatalogIcon(if (asGrid) R.drawable.ic_grid else R.drawable.ic_list,
                                if (asGrid) "方块视图" else "横条视图", Modifier.size(21.dp))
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
        CatalogChoiceAnchor(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(12.dp))
            Text(chosen.ifBlank { "未选" }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.ArrowDropDown, contentDescription = null, Modifier.size(20.dp))
        }
        CatalogMenu(menu, onDismissRequest = { menu = false }) {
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
internal fun CatalogChoiceAnchor(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val design = LocalCatalogDesign.current
    val shape = design.controlShape
    val soft = design == CatalogDesign.Soft
    Surface(onClick = onClick, modifier = modifier.heightIn(min = 48.dp).clip(shape)
        .then(if (soft) Modifier.recessedEdge(shape) else Modifier),
        shape = shape, color = if (soft) colors.softRecess() else colors.surfaceContainerLow,
        contentColor = colors.onBackground) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            content = content)
    }
}

@Composable
internal fun CatalogFabricCard(model: InventoryModel, fabric: Fabric, grid: Boolean, selecting: Boolean,
                               selected: Boolean, motion: Boolean, showBackground: Boolean, modifier: Modifier,
                               open: () -> Unit, use: () -> Unit,
                               more: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val design = LocalCatalogDesign.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = animateFloatAsState(if (motion && pressed) 0.99f else 1f,
        tween(if (!motion) 0 else if (pressed) 95 else 175, easing = catalogMotionEasing), label = "cardPress")
    val flat = design == CatalogDesign.Warm && !grid && !showBackground && !selected
    val soft = design == CatalogDesign.Soft
    val cardShape = catalogCardShape
    val supporting = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant
    val thumb: @Composable (Modifier) -> Unit = { size ->
        val id = fabric.photoIds.firstOrNull()
        val thumbShape = RoundedCornerShape(12.dp)
        Box(size.clip(thumbShape).background(colors.softRecess()).then(if (soft)
            Modifier.recessedEdge(thumbShape) else Modifier),
            contentAlignment = Alignment.Center) {
            if (id != null) FabricImage(model, id, "布料封面", Modifier.matchParentSize().padding(if (soft) 2.dp else 0.dp)
                .clip(RoundedCornerShape(10.dp)))
            else CatalogIcon(R.drawable.ic_photo, "无照片", Modifier.size(22.dp))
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
            if (details.isNotEmpty()) Surface(
                color = if (design == CatalogDesign.Warm) Color.Transparent else colors.surfaceVariant,
                contentColor = colors.onSurfaceVariant, shape = RoundedCornerShape(5.dp)) {
                Text(details, Modifier.padding(horizontal = if (design == CatalogDesign.Warm) 0.dp else 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (fabric.isLowStock && !fabric.archived && !fabric.trashed) Text("低库存", color = colors.error, style = MaterialTheme.typography.labelSmall)
            if (fabric.trashed || fabric.archived) Text(if (fabric.trashed) "回收站" else "已归档", style = MaterialTheme.typography.labelSmall)
            if (selecting) Text(if (selected) "已选中" else "未选中", style = MaterialTheme.typography.labelSmall)
        }
    }
    val canUse = !selecting && !fabric.archived && !fabric.trashed && fabric.remaining != 0L
    val action = if (fabric.remaining == null) "补录" else "用布"
    Surface(onClick = open, modifier = modifier
        .padding(vertical = if (soft) 3.dp else 0.dp)
        .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
        .then(if (soft) Modifier.catalogRelief(5.dp, cardShape) else Modifier),
        interactionSource = interaction, shape = cardShape,
        color = when {
            flat -> Color.Transparent
            soft && !selected -> colors.catalogSoftSurface
            else -> colors.catalogCardColor(selected)
        },
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface) {
        if (grid) {
            Column(Modifier.fillMaxWidth().padding(9.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth()) {
                    thumb(Modifier.fillMaxWidth().aspectRatio(1f))
                    if (!selecting) Box(Modifier.align(Alignment.TopEnd).padding(5.dp)) {
                        if (soft) more() else Surface(shape = catalogShape, color = colors.surface.copy(alpha = 0.94f)) { more() }
                    }
                }
                summary(Modifier.fillMaxWidth())
                if (canUse) TextButton(onClick = use) {
                    CatalogIcon(R.drawable.ic_scissors, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(action)
                }
            }
        } else Column {
          Row(Modifier.fillMaxWidth().padding(horizontal = if (flat) 0.dp else 9.dp, vertical = 9.dp),
              verticalAlignment = Alignment.CenterVertically) {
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
          if (flat) HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.38f))
        }
    }
}
