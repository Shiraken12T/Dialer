package dev.shiraken.aura.ui.detail

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraDialog
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.AuraTextField
import dev.shiraken.aura.core.design.Card
import dev.shiraken.aura.core.design.Divider
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.SettingRow
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.data.ContactMeta

/** Tags and "how you know them" for one contact; kept on this phone only. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagsCard(key: String, modifier: Modifier = Modifier) {
    val c = Aura.colors
    val all by ContactMeta.all.collectAsStateWithLifecycle()
    val meta = all[key] ?: dev.shiraken.aura.data.Meta()
    var addingTag by remember { mutableStateOf(false) }
    var editingMet by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }

    Card(modifier) {
        SettingRow(
            "How you know them",
            subtitle = meta.howMet.ifBlank { "Add where you met or who they are" },
            icon = AuraIcons.Users,
            onClick = { text = meta.howMet; editingMet = true },
            trailing = { Icon(AuraIcons.Edit, tint = c.textFaint, size = 18.dp) },
        )
        Divider(inset = 68.dp)
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(AuraIcons.Tag, tint = c.accent, size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Txt("Tags", style = Aura.type.label, color = c.textMuted)
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                meta.tags.forEach { t ->
                    TagPill(t, removable = true) { ContactMeta.update(key) { m -> m.copy(tags = m.tags - t) } }
                }
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(c.accentSoft)
                        .pressable(pressedScale = 0.94f) { text = ""; addingTag = true }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(AuraIcons.Plus, tint = c.accent, size = 14.dp)
                    Spacer(Modifier.width(4.dp))
                    Txt("Add tag", style = Aura.type.label, color = c.accent)
                }
            }
        }
    }

    if (addingTag) {
        // Suggest tags already used on other contacts.
        val suggestions = remember(all) { ContactMeta.allTags() }.filter { it !in meta.tags }.take(12)
        fun add(t: String) {
            if (t.isNotBlank()) ContactMeta.update(key) { m -> m.copy(tags = m.tags + t.trim()) }
            addingTag = false
        }
        AuraDialog(
            title = "Add tag",
            onDismiss = { addingTag = false },
            confirmText = "Add",
            onConfirm = { add(text) },
        ) {
            AuraTextField(text, { text = it.replace("\n", "") }, "Work, Family, Gym…", leading = AuraIcons.Tag)
            if (suggestions.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestions.forEach { s -> TagPill(s, removable = false) { add(s) } }
                }
            }
        }
    }

    if (editingMet) {
        AuraDialog(
            title = "How you know them",
            onDismiss = { editingMet = false },
            confirmText = "Save",
            onConfirm = {
                ContactMeta.update(key) { it.copy(howMet = text.trim()) }
                editingMet = false
            },
        ) {
            AuraTextField(text, { text = it }, "Met at Riya's wedding, plumber from the society group…", leading = AuraIcons.Users)
        }
    }
}

@Composable
fun TagPill(text: String, removable: Boolean, onClick: () -> Unit) {
    val c = Aura.colors
    Row(
        Modifier
            .clip(CircleShape)
            .background(c.surfaceHigh)
            .pressable(pressedScale = 0.94f, onClick = onClick)
            .padding(start = 12.dp, end = if (removable) 8.dp else 12.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(text, style = Aura.type.label, color = c.text)
        if (removable) {
            Spacer(Modifier.width(4.dp))
            Icon(AuraIcons.Close, tint = c.textMuted, size = 14.dp)
        }
    }
}
