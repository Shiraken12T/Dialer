package dev.shiraken.aura.ui.contacts

import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.core.design.bounceScroll
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraButton
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.Avatar
import dev.shiraken.aura.core.design.ButtonStyle
import dev.shiraken.aura.core.design.Card
import dev.shiraken.aura.core.design.Divider
import dev.shiraken.aura.core.design.EmptyState
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.TopBar
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.core.util.PhoneFormat
import dev.shiraken.aura.data.DuplicateGroup
import dev.shiraken.aura.data.Duplicates
import dev.shiraken.aura.ui.AppViewModel

/** Review contacts that look like the same person and merge them, one group or all at once. */
@Composable
fun DuplicatesScreen(vm: AppViewModel, onOpen: (Long) -> Unit, onBack: () -> Unit) {
    val c = Aura.colors
    val context = LocalContext.current
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    val groups = remember(contacts) { Duplicates.find(contacts) }
    var dismissed by remember { mutableStateOf(setOf<String>()) }
    val visible = groups.filter { it.key !in dismissed }

    Column(Modifier.fillMaxSize().background(c.bg)) {
        TopBar("Merge duplicates", onBack = onBack)
        if (visible.isEmpty()) {
            EmptyState(AuraIcons.Check, "All tidy", "No contacts look like duplicates right now.", Modifier.padding(top = 60.dp))
            return@Column
        }
        LazyColumn(Modifier.weight(1f).bounceScroll(), contentPadding = PaddingValues(bottom = 120.dp), flingBehavior = glideFling()) {
            item(key = "intro") {
                Txt(
                    "These contacts share a number or a name. Merging links them into one card; nothing in your accounts is deleted.",
                    style = Aura.type.caption, color = c.textMuted,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }
            items(visible, key = { it.key }) { g ->
                GroupCard(
                    g,
                    onOpen = onOpen,
                    onMerge = {
                        vm.mergeContacts(g.contacts.map { it.id }) { ok ->
                            Toast.makeText(context, if (ok) "Merged into ${g.contacts.first().name}" else "Couldn't merge these", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onSkip = { dismissed = dismissed + g.key },
                    modifier = Modifier.animateItem(),
                )
            }
        }
        if (visible.size > 1) {
            Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                AuraButton(
                    "Merge all ${visible.size}", icon = AuraIcons.Merge, modifier = Modifier.fillMaxWidth(),
                    onClick = { visible.forEach { g -> vm.mergeContacts(g.contacts.map { it.id }) } },
                )
            }
        }
    }
}

@Composable
private fun GroupCard(g: DuplicateGroup, onOpen: (Long) -> Unit, onMerge: () -> Unit, onSkip: () -> Unit, modifier: Modifier = Modifier) {
    val c = Aura.colors
    val context = LocalContext.current
    val enter = remember { Animatable(0.9f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 380f)) }
    Card(modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().graphicsLayer { scaleX = enter.value; scaleY = enter.value }) {
        Column {
            Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clip(CircleShape).background(c.accentSoft).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Txt(g.reason, style = Aura.type.label, color = c.accent)
                }
            }
            g.contacts.forEachIndexed { i, ct ->
                if (i > 0) Divider(inset = 68.dp)
                Row(
                    Modifier.fillMaxWidth().pressable(pressedScale = 0.98f) { onOpen(ct.id) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(ct.name, ct.photoUri, size = 40.dp, seed = ct.name)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Txt(ct.name, style = Aura.type.subtitle, maxLines = 1)
                        Txt(ct.phones.joinToString(" · ") { PhoneFormat.format(context, it.number) }.ifBlank { "No number" }, style = Aura.type.caption, color = c.textMuted, maxLines = 1)
                    }
                    if (i == 0) Txt("Keeps", style = Aura.type.caption, color = c.success)
                }
            }
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                AuraButton("Not the same", style = ButtonStyle.Ghost, onClick = onSkip)
                AuraButton("Merge", icon = AuraIcons.Merge, onClick = onMerge)
            }
        }
    }
}
