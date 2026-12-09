package dev.shiraken.aura.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraButton
import dev.shiraken.aura.core.design.AuraDialog
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.AuraTextField
import dev.shiraken.aura.core.design.ButtonStyle
import dev.shiraken.aura.core.design.Card
import dev.shiraken.aura.core.design.Divider
import dev.shiraken.aura.core.design.IconButton
import dev.shiraken.aura.core.design.SettingRow
import dev.shiraken.aura.core.design.TopBar
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.bounceScroll
import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.data.DEFAULT_QUICK_REPLIES
import dev.shiraken.aura.data.Settings
import dev.shiraken.aura.ui.AppViewModel

/** Edit the messages offered when declining a call. */
@Composable
fun QuickRepliesScreen(vm: AppViewModel, settings: Settings, onBack: () -> Unit) {
    val c = Aura.colors
    var editing by remember { mutableStateOf<Int?>(null) } // -1 = new
    var text by remember { mutableStateOf("") }
    fun save(list: List<String>) = vm.updateSettings { it.copy(quickReplies = list) }

    Column(Modifier.fillMaxSize().background(c.bg)) {
        TopBar("Quick replies", onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .bounceScroll()
                .verticalScroll(rememberScrollState(), flingBehavior = glideFling())
                .navigationBarsPadding()
                .padding(bottom = 32.dp),
        ) {
            Txt(
                "Shown when you tap “Reply with message” on an incoming call. The call is declined and the caller gets your text.",
                style = Aura.type.body, color = c.textMuted,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                settings.quickReplies.forEachIndexed { i, r ->
                    if (i > 0) Divider(inset = 68.dp)
                    SettingRow(
                        r, icon = AuraIcons.Message,
                        onClick = { editing = i; text = r },
                        trailing = {
                            IconButton(AuraIcons.Close, onClick = { save(settings.quickReplies.filterIndexed { j, _ -> j != i }) },
                                tint = c.textMuted, size = 36.dp, iconSize = 18.dp, description = "Remove")
                        },
                    )
                }
                if (settings.quickReplies.isNotEmpty()) Divider(inset = 68.dp)
                SettingRow("Add a reply", icon = AuraIcons.Plus, onClick = { editing = -1; text = "" })
            }
            Spacer(Modifier.height(16.dp))
            AuraButton(
                "Reset to defaults", style = ButtonStyle.Ghost,
                modifier = Modifier.padding(horizontal = 16.dp),
                onClick = { save(DEFAULT_QUICK_REPLIES) },
            )
        }
    }

    editing?.let { i ->
        AuraDialog(
            title = if (i < 0) "New reply" else "Edit reply",
            onDismiss = { editing = null },
            confirmText = "Save",
            onConfirm = {
                val t = text.trim().replace('\n', ' ')
                if (t.isNotEmpty()) {
                    val list = settings.quickReplies.toMutableList()
                    if (i < 0) list += t else list[i] = t
                    save(list)
                }
                editing = null
            },
        ) {
            AuraTextField(text, { text = it }, "Message", leading = AuraIcons.Message)
        }
    }
}
