// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import android.content.Context
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.PopupTools
import helium314.keyboard.latin.utils.PopupTools.toPref
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.getStringResourceOrName
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.GetIconOrEmpty
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.dialogs.ThreeButtonAlertDialog
import helium314.keyboard.settings.dialogs.dialogItemGap
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

private fun getToolName(tool: String, context: Context) =
    if (tool == PopupTools.LANGUAGE_SWITCH) context.getString(R.string.switch_language)
    else tool.lowercase().getStringResourceOrName("", context)

/** Selects the tools in the popup of comma or enter key */
@Composable
fun PopupToolsPreference(setting: Setting, default: String) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val changes = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()?.value ?: 0
    var showDialog by rememberSaveable { mutableStateOf(false) }
    val tools = remember(changes, showDialog) { PopupTools.parse(prefs.getString(setting.key, default)!!) }
    Preference(
        name = setting.title,
        description = if (tools.isEmpty()) stringResource(R.string.popup_tools_none) else tools.joinToString { getToolName(it, ctx) },
        onClick = { showDialog = true },
    )
    if (showDialog)
        PopupToolsDialog(
            title = setting.title,
            description = setting.description,
            initialTools = tools,
            isComma = setting.key == Settings.PREF_COMMA_POPUP_TOOLS,
            onDismissRequest = { showDialog = false },
            onConfirmed = {
                prefs.edit { if (it.toPref() == default) remove(setting.key) else putString(setting.key, it.toPref()) }
                KeyboardSwitcher.getInstance().setThemeNeedsReload()
            },
            onDefault = if (!prefs.contains(setting.key)) null else ({
                prefs.edit { remove(setting.key) }
                KeyboardSwitcher.getInstance().setThemeNeedsReload()
            }),
        )
}

@Composable
private fun PopupToolsDialog(
    title: String,
    description: String?,
    initialTools: List<String>,
    isComma: Boolean,
    onDismissRequest: () -> Unit,
    onConfirmed: (List<String>) -> Unit,
    onDefault: (() -> Unit)?,
) {
    val ctx = LocalContext.current
    var toolString by rememberSaveable { mutableStateOf(initialTools.toPref()) }
    val tools = PopupTools.parse(toolString)
    val isFull = tools.size >= PopupTools.MAX_TOOLS
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        // only selected tools can be moved
        val current = PopupTools.parse(toolString).toMutableList()
        val fromIndex = current.indexOf(from.key)
        val toIndex = current.indexOf(to.key)
        if (fromIndex >= 0 && toIndex >= 0)
            toolString = current.apply { add(toIndex, removeAt(fromIndex)) }.toPref()
    }
    ThreeButtonAlertDialog(
        onDismissRequest = onDismissRequest,
        onConfirmed = { onConfirmed(tools) },
        onNeutral = { onDismissRequest(); onDefault?.invoke() },
        neutralButtonText = if (onDefault != null) stringResource(R.string.button_default) else null,
        title = { Text(title) },
        content = {
            Column {
                if (description != null)
                    Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ToolsPopupPreview(tools, isComma)
                Text(
                    stringResource(if (isFull) R.string.popup_tools_full else R.string.popup_tools_count, tools.size, PopupTools.MAX_TOOLS),
                    Modifier.padding(bottom = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(dialogItemGap)) {
                    items(tools, key = { it }) { tool ->
                        ReorderableItem(reorderState, key = tool) { dragging ->
                            val elevation by animateDpAsState(if (dragging) 4.dp else 0.dp)
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surfaceBright,
                                shadowElevation = elevation
                            ) {
                                Row(Modifier.heightIn(min = 52.dp).longPressDraggableHandle().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(32.dp, 48.dp).draggableHandle(), contentAlignment = Alignment.CenterStart) {
                                        Icon(painterResource(R.drawable.ic_drag_indicator), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    ToolLabel(tool, getHiddenReason(tool, isComma), Modifier.weight(1f))
                                    IconButton(onClick = { toolString = (tools - tool).toPref() }) {
                                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.remove) + " " + getToolName(tool, ctx))
                                    }
                                }
                            }
                        }
                    }
                    item(key = "header") {
                        Text(
                            stringResource(R.string.popup_tools_add),
                            Modifier.padding(top = 12.dp, bottom = 4.dp),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    items(PopupTools.available.filterNot { it in tools }, key = { it }) { tool ->
                        Row(
                            Modifier
                                .heightIn(min = 48.dp)
                                .alpha(if (isFull) 0.38f else 1f)
                                .clickable(!isFull, role = Role.Button) { toolString = (tools + tool).toPref() },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ToolLabel(tool, null, Modifier.weight(1f))
                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                Icon(painterResource(R.drawable.ic_plus), stringResource(R.string.add))
                            }
                        }
                    }
                }
            }
        },
    )
}

/** tools that can be reached in another way are not in the popup */
@Composable
private fun getHiddenReason(tool: String, isComma: Boolean): String? {
    val prefs = LocalContext.current.prefs()
    return when {
        tool == PopupTools.LANGUAGE_SWITCH && !RichInputMethodManager.canSwitchLanguage() -> stringResource(R.string.popup_tools_needs_language)
        !isComma -> null
        tool == "EMOJI" && prefs.getBoolean(Settings.PREF_SHOW_EMOJI_KEY, Defaults.PREF_SHOW_EMOJI_KEY)
            || tool == PopupTools.LANGUAGE_SWITCH && prefs.getBoolean(Settings.PREF_SHOW_LANGUAGE_SWITCH_KEY, Defaults.PREF_SHOW_LANGUAGE_SWITCH_KEY)
            -> stringResource(R.string.popup_tools_has_key)
        else -> null
    }
}

@Composable
private fun ToolLabel(tool: String, hint: String?, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.clearAndSetSemantics { }) { KeyboardIconsSet.instance.GetIconOrEmpty(PopupTools.getIconName(tool)) }
        Column(Modifier.padding(start = 8.dp)) {
            Text(getToolName(tool, LocalContext.current), style = MaterialTheme.typography.bodyLarge)
            if (hint != null)
                Text(
                    hint,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // more lines cause endless layout changes in the reorderable list
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall
                )
        }
    }
}

/** looks like the popup, so it's clear what the order means */
@Composable
private fun ToolsPopupPreview(tools: List<String>, isComma: Boolean) {
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 2.dp) {
            Row(Modifier.padding(4.dp).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                if (tools.isEmpty())
                    Text(stringResource(R.string.popup_tools_none), Modifier.padding(horizontal = 16.dp))
                tools.forEachIndexed { index, tool ->
                    val isBelowFinger = index == if (isComma) 0 else tools.lastIndex
                    Surface(
                        shape = MaterialTheme.shapes.extraLarge,
                        color = if (isBelowFinger) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        CompositionLocalProvider(LocalContentColor provides
                                if (isBelowFinger) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) {
                            Box(Modifier.size(40.dp).padding(4.dp), contentAlignment = Alignment.Center) {
                                KeyboardIconsSet.instance.GetIconOrEmpty(PopupTools.getIconName(tool))
                            }
                        }
                    }
                }
            }
        }
    }
}
