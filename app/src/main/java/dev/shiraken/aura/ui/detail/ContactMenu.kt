package dev.shiraken.aura.ui.detail

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraSheet
import dev.shiraken.aura.core.design.Avatar
import dev.shiraken.aura.core.design.Divider
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.data.ContactDetail
import kotlinx.coroutines.delay

/** One entry in the contact menu. */
class MenuAction(val icon: ImageVector, val label: String, val danger: Boolean = false, val onClick: () -> Unit)

/**
 * The three-dot menu: who you're acting on, a row of large quick tiles, then grouped actions with
 * the destructive ones set apart. Each block springs in a beat after the one above.
 */
@Composable
fun ContactMenu(
    title: String,
    subtitle: String?,
    photoUri: String?,
    seed: String?,
    tiles: List<MenuAction>,
    actions: List<MenuAction>,
    danger: List<MenuAction>,
    onDismiss: () -> Unit,
) {
    AuraSheet(onDismiss = onDismiss) { dismiss ->
        val run: (MenuAction) -> Unit = { dismiss(); it.onClick() }
        Pop(0) {
            Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(title, photoUri, size = 56.dp, seed = seed)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Txt(title, style = Aura.type.title, maxLines = 1)
                    if (!subtitle.isNullOrBlank()) Txt(subtitle, style = Aura.type.caption, color = Aura.colors.textMuted, maxLines = 1)
                }
            }
        }
        if (tiles.isNotEmpty()) {
            Pop(1) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    tiles.forEach { Tile(it) { run(it) } }
                }
            }
        }
        if (actions.isNotEmpty()) Pop(2) { Group(actions, run) }
        if (danger.isNotEmpty()) Pop(3) { Group(danger, run) }
    }
}

@Composable
private fun Pop(index: Int, content: @Composable () -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * 45L)
        a.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 420f))
    }
    Box(
        Modifier.graphicsLayer {
            alpha = a.value.coerceIn(0f, 1f)
            translationY = (1f - a.value) * 36.dp.toPx()
        },
    ) { content() }
}

@Composable
private fun RowScope.Tile(action: MenuAction, onClick: () -> Unit) {
    val c = Aura.colors
    Column(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(22.dp))
            .background(c.accentSoft)
            .pressable(pressedScale = 0.9f, haptic = true, onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(action.icon, tint = c.accent, size = 24.dp)
        Spacer(Modifier.height(8.dp))
        Txt(action.label, style = Aura.type.label, maxLines = 1, align = TextAlign.Center)
    }
}

@Composable
private fun Group(actions: List<MenuAction>, run: (MenuAction) -> Unit) {
    val c = Aura.colors
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 10.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(c.text.copy(alpha = 0.06f)),
    ) {
        actions.forEachIndexed { i, a ->
            if (i > 0) Divider(inset = 52.dp)
            val tint: Color = if (a.danger) c.danger else c.text
            Row(
                Modifier.fillMaxWidth().pressable(pressedScale = 0.97f) { run(a) }.padding(horizontal = 18.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(a.icon, tint = tint, size = 20.dp)
                Spacer(Modifier.width(14.dp))
                Txt(a.label, style = Aura.type.subtitle, color = tint)
            }
        }
    }
}

/**
 * The vCard put in a contact's QR code. Only what you'd hand someone — name, numbers, emails,
 * work and website; notes, address, birthday and custom fields stay private.
 */
fun qrCardFor(d: ContactDetail): String {
    fun esc(v: String) = v.replace("\\", "\\\\").replace("\n", "\\n").replace(",", "\\,").replace(";", "\\;")
    return buildString {
        appendLine("BEGIN:VCARD")
        appendLine("VERSION:3.0")
        appendLine("N:${esc(d.familyName)};${esc(d.givenName.ifBlank { if (d.familyName.isBlank()) d.name else "" })};;;")
        appendLine("FN:${esc(d.name)}")
        d.phones.forEach { appendLine("TEL;TYPE=CELL:${it.number}") }
        d.emails.forEach { appendLine("EMAIL:${esc(it.value)}") }
        if (d.company.isNotBlank()) appendLine("ORG:${esc(d.company)}")
        if (d.title.isNotBlank()) appendLine("TITLE:${esc(d.title)}")
        if (d.website.isNotBlank()) appendLine("URL:${d.website}")
        append("END:VCARD")
    }
}
