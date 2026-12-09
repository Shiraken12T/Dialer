package dev.shiraken.aura.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.GlassBackdrop
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.glass
import dev.shiraken.aura.core.design.pressable

/** One button in the selection bar. */
class SelectionAction(val icon: ImageVector, val label: String, val danger: Boolean = false, val onClick: () -> Unit)

/** An avatar that turns into a check mark while its row is selected. */
@Composable
fun SelectableAvatar(selected: Boolean, size: Dp, avatar: @Composable () -> Unit) {
    val c = Aura.colors
    val scale by animateFloatAsState(if (selected) 1f else 0f, Aura.motion.bouncy(), label = "check")
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        avatar()
        if (scale > 0.01f) {
            Box(
                Modifier
                    .size(size)
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .clip(CircleShape)
                    .background(c.accent),
                contentAlignment = Alignment.Center,
            ) { Icon(AuraIcons.Check, tint = c.onAccent, size = size * 0.45f) }
        }
    }
}

/** Row background while selected. */
@Composable
fun Modifier.selectedTint(selected: Boolean): Modifier =
    if (selected) background(Aura.colors.accent.copy(alpha = if (Aura.colors.isDark) 0.16f else 0.10f)) else this

/**
 * Floating glass bar shown in place of the tab bar while items are selected: close, count,
 * select all, then the actions.
 */
@Composable
fun SelectionBar(
    backdrop: GlassBackdrop,
    count: Int,
    allSelected: Boolean,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    actions: List<SelectionAction>,
    modifier: Modifier = Modifier,
) {
    val c = Aura.colors
    Column(
        modifier
            .shadow(18.dp, androidx.compose.foundation.shape.RoundedCornerShape(32.dp), ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f))
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(32.dp))
            .glass(backdrop, androidx.compose.foundation.shape.RoundedCornerShape(32.dp))
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).pressable(pressedScale = 0.88f, onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Icon(AuraIcons.Close, tint = c.text, size = 20.dp, description = "Stop selecting") }
            Spacer(Modifier.width(6.dp))
            AnimatedContent(count, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "count", modifier = Modifier.weight(1f)) { n ->
                Txt("$n selected", style = Aura.type.subtitle, color = c.text)
            }
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(c.accent.copy(alpha = 0.16f))
                    .pressable(pressedScale = 0.92f, onClick = onSelectAll)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) { Txt(if (allSelected) "Select none" else "Select all", style = Aura.type.label, color = c.accent) }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.padding(horizontal = 4.dp)) {
            actions.forEach { a ->
                Column(
                    Modifier
                        .weight(1f)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                        .pressable(pressedScale = 0.9f, onClick = a.onClick)
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(a.icon, tint = if (a.danger) c.danger else c.text, size = 22.dp)
                    Spacer(Modifier.height(4.dp))
                    Txt(a.label, style = Aura.type.caption, color = if (a.danger) c.danger else c.textMuted, maxLines = 1)
                }
            }
        }
    }
}

