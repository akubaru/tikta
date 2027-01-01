// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import helium314.keyboard.latin.R

private val outerCorner = 20.dp
private val innerCorner = 4.dp

/** space between [DialogItem]s */
val dialogItemGap = 2.dp

/** Dialogs get larger when they appear. They need to be removed immediately, so disappearing is animated by the system. */
@Composable
fun Modifier.dialogAnimation(): Modifier {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect { window?.setWindowAnimations(R.style.DialogExitAnimation) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, spring(0.7f, Spring.StiffnessMediumLow)) }
    return graphicsLayer {
        val scale = 0.85f + 0.15f * progress.value
        scaleX = scale
        scaleY = scale
        alpha = (progress.value * 2).coerceIn(0f, 1f)
    }
}

/** Button that gets less round while it's pressed */
@Composable
fun DialogButton(text: String, colors: ButtonColors, enabled: Boolean = true, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 8.dp else 20.dp, spring(0.6f, Spring.StiffnessMedium))
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = colors,
        shape = RoundedCornerShape(corner.coerceAtLeast(0.dp)),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        interactionSource = interactionSource
    ) { Text(text) }
}

/** An entry in the list of a dialog that can't be selected, see also the other functions with this name. */
@Composable
fun DialogItem(isFirst: Boolean, isLast: Boolean, content: @Composable RowScope.() -> Unit) =
    DialogItem(isFirst, isLast, false, null, { it }, content)

/** An entry in the list of a dialog where one can be [selected]. */
@Composable
fun SelectableDialogItem(isFirst: Boolean, isLast: Boolean, selected: Boolean, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    DialogItem(isFirst, isLast, selected, interactionSource,
        { it.selectable(selected, interactionSource, ripple(), role = Role.RadioButton, onClick = onClick) }, content)
}

/** Radio button for a [SelectableDialogItem], which handles the clicks. */
@Composable
fun DialogItemRadioButton(selected: Boolean) =
    RadioButton(selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.onSecondaryContainer))

/** An entry in the list of a dialog that can be switched on and off. */
@Composable
fun ToggleableDialogItem(isFirst: Boolean, isLast: Boolean, checked: Boolean, onCheckedChange: (Boolean) -> Unit, content: @Composable RowScope.() -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    DialogItem(isFirst, isLast, false, interactionSource,
        { it.toggleable(checked, interactionSource, ripple(), role = Role.Switch, onValueChange = onCheckedChange) }, content)
}

@Composable
private fun DialogItem(
    isFirst: Boolean,
    isLast: Boolean,
    selected: Boolean,
    interactionSource: MutableInteractionSource?,
    clickModifier: (Modifier) -> Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val pressed = interactionSource?.collectIsPressedAsState()?.value == true
    val colors = MaterialTheme.colorScheme
    val color by animateColorAsState(if (selected) colors.secondaryContainer else colors.surfaceBright)
    val top by animateDpAsState(if (isFirst || selected || pressed) outerCorner else innerCorner)
    val bottom by animateDpAsState(if (isLast || selected || pressed) outerCorner else innerCorner)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(top, top, bottom, bottom),
        color = color,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface,
    ) {
        Row(
            modifier = clickModifier(Modifier).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}
