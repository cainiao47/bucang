package io.github.cainiao47.bucang

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

internal val LocalCatalogMotion = staticCompositionLocalOf { true }
internal val ColorScheme.catalogPanelColor @Composable get() = when (LocalCatalogDesign.current) {
    CatalogDesign.Warm -> lerp(background, surface, 0.73f)
    CatalogDesign.Soft -> lerp(background, surfaceContainer, 0.65f)
}

internal val ColorScheme.catalogSoftSurface get() = lerp(background, surfaceContainer, 0.28f)

internal val ColorScheme.catalogSheetColor @Composable get() =
    catalogPanelColor.copy(alpha = if (LocalCatalogDesign.current == CatalogDesign.Warm) 0.96f else 1f)

@Composable
internal fun Modifier.catalogRowRelief(shape: Shape): Modifier =
    if (LocalCatalogDesign.current == CatalogDesign.Soft)
        padding(vertical = 2.dp).catalogRelief(3.dp, shape) else this

@Composable
internal fun CatalogPrimaryButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = catalogShape, colors: ButtonColors? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val theme = MaterialTheme.colorScheme
    val resolved = colors ?: if (LocalCatalogDesign.current == CatalogDesign.Warm)
        ButtonDefaults.buttonColors(containerColor = theme.primaryContainer, contentColor = theme.onPrimaryContainer)
    else ButtonDefaults.buttonColors()
    CatalogButton(onClick, modifier, enabled, shape, resolved, ButtonDefaults.ContentPadding, content)
}

@Composable
internal fun CatalogSecondaryButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = catalogShape, colors: ButtonColors? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val theme = MaterialTheme.colorScheme
    CatalogButton(onClick, modifier, enabled, shape, colors ?: ButtonDefaults.buttonColors(
        containerColor = lerp(theme.background, theme.surfaceContainer, 0.46f),
        contentColor = theme.onBackground,
    ), contentPadding, content)
}

@Composable
private fun CatalogButton(
    onClick: () -> Unit, modifier: Modifier, enabled: Boolean, shape: Shape,
    colors: ButtonColors, contentPadding: PaddingValues, content: @Composable RowScope.() -> Unit,
) {
    val motion = LocalCatalogMotion.current
    val design = LocalCatalogDesign.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val depth by animateDpAsState(if (pressed) 1.dp else 2.dp,
        tween(if (!motion) 0 else if (pressed) 95 else 180, easing = catalogMotionEasing),
        label = "actionElevation")
    Button(onClick = onClick, enabled = enabled, shape = shape, colors = colors,
        interactionSource = interaction, elevation = null, contentPadding = contentPadding,
        modifier = modifier.heightIn(min = 48.dp).then(when (design) {
            CatalogDesign.Warm -> Modifier.catalogPress(pressed, motion, scale = 0.985f)
            CatalogDesign.Soft -> Modifier.padding(vertical = 2.dp).catalogPress(pressed, motion, scale = 0.975f)
                .then(if (enabled) Modifier.catalogRelief(depth, shape) else Modifier)
        }), content = content)
}

@Composable
internal fun CatalogInput(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    label: (@Composable () -> Unit)? = null, singleLine: Boolean = false, isError: Boolean = false, enabled: Boolean = true,
    minLines: Int = 1, maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    supportingText: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val theme = MaterialTheme.colorScheme
    val design = LocalCatalogDesign.current
    val dark = theme.background.luminance() < 0.25f
    val shape = design.controlShape
    val base = if (design == CatalogDesign.Warm) theme.surfaceContainerLow
        else lerp(theme.background, theme.onBackground, if (dark) 0.045f else 0.035f)
    // Keep the focus and error indicators provided by Material, including keyboard focus.
    val finish = if (design == CatalogDesign.Soft) Modifier.recessedEdge(shape)
        else Modifier.border(1.dp, theme.outlineVariant.copy(alpha = 0.38f), shape)
    TextField(value, onValueChange, modifier.clip(shape).then(finish), label = label, shape = shape,
        singleLine = singleLine, isError = isError, enabled = enabled, minLines = minLines, maxLines = maxLines,
        placeholder = placeholder, trailingIcon = trailingIcon,
        supportingText = supportingText, keyboardOptions = keyboardOptions, visualTransformation = visualTransformation,
        colors = TextFieldDefaults.colors(focusedContainerColor = base, unfocusedContainerColor = base,
            disabledContainerColor = base, errorContainerColor = base, unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent))
}

@Composable
internal fun CatalogPanel(
    modifier: Modifier = Modifier, shape: Shape = catalogPanelShape,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val design = LocalCatalogDesign.current
    OutlinedCard(modifier = modifier.then(if (design == CatalogDesign.Soft)
        Modifier.padding(vertical = 3.dp).catalogRelief(3.dp, shape) else Modifier), shape = shape,
        colors = CardDefaults.cardColors(containerColor = colors.catalogPanelColor, contentColor = colors.onSurface),
        border = BorderStroke(1.dp, if (design == CatalogDesign.Soft) Color.Transparent else colors.outlineVariant.copy(alpha = 0.38f)),
        content = content)
}

@Composable
internal fun CatalogDialog(
    onDismissRequest: () -> Unit, confirmButton: @Composable () -> Unit, modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null, title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null, properties: DialogProperties = DialogProperties(),
) {
    val shape = catalogPanelShape
    AlertDialog(onDismissRequest = onDismissRequest, confirmButton = confirmButton,
        modifier = modifier.catalogRowRelief(shape), dismissButton = dismissButton, title = title,
        text = text, properties = properties, shape = shape,
        containerColor = MaterialTheme.colorScheme.catalogPanelColor, tonalElevation = 0.dp)
}

@Composable
internal fun CatalogMenu(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val soft = LocalCatalogDesign.current == CatalogDesign.Soft
    val shape = catalogCardShape
    DropdownMenu(expanded, onDismissRequest, shape = shape,
        modifier = if (soft) Modifier.softContour(shape) else Modifier,
        containerColor = if (soft) colors.catalogSoftSurface else colors.catalogPanelColor,
        tonalElevation = 0.dp, shadowElevation = if (soft) 3.dp else 4.dp,
        border = if (soft) null else BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.32f)), content = content)
}
