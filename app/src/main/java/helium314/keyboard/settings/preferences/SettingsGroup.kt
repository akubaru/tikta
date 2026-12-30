// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/** background of the settings screens, [SettingsItem]s stand out on it */
val settingsBackground: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceContainer

enum class IconAccent { PRIMARY, SECONDARY, TERTIARY }

val LocalIconAccent = staticCompositionLocalOf { IconAccent.SECONDARY }

private val outerCorner = 24.dp
private val innerCorner = 4.dp
private val itemGap = 2.dp

/** A card that should contain [SettingsItem]s. */
@Composable
fun SettingsGroup(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
        if (title != null)
            PreferenceCategory(title)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(outerCorner)), content = content)
    }
}

@Composable
fun SettingsItem(isFirst: Boolean, content: @Composable () -> Unit) {
    Column {
        if (!isFirst) Spacer(Modifier.height(itemGap))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(innerCorner),
            color = MaterialTheme.colorScheme.surfaceBright,
            content = content
        )
    }
}

/** Like a [SettingsItem] inside a [SettingsGroup], but for use in lazy lists where a common parent is not possible. */
@Composable
fun SettingsListItem(isFirst: Boolean, isLast: Boolean, content: @Composable () -> Unit) {
    val top = if (isFirst) outerCorner else innerCorner
    val bottom = if (isLast) outerCorner else innerCorner
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = if (isLast) 12.dp else itemGap),
        shape = RoundedCornerShape(top, top, bottom, bottom),
        color = MaterialTheme.colorScheme.surfaceBright,
        content = content
    )
}

@Composable
fun RoundIcon(@DrawableRes icon: Int, name: String?) {
    val colors = MaterialTheme.colorScheme
    val (background, foreground) = when (LocalIconAccent.current) {
        IconAccent.PRIMARY -> colors.primaryContainer to colors.onPrimaryContainer
        IconAccent.SECONDARY -> colors.secondaryContainer to colors.onSecondaryContainer
        IconAccent.TERTIARY -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    Box(Modifier.size(40.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), name, Modifier.size(22.dp), tint = foreground)
    }
}
