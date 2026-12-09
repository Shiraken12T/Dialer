package dev.shiraken.aura.ui.common

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.AuraSheet
import dev.shiraken.aura.core.design.Card
import dev.shiraken.aura.core.design.Divider
import dev.shiraken.aura.core.design.EmptyState
import dev.shiraken.aura.core.design.IconButton
import dev.shiraken.aura.core.design.SettingRow
import dev.shiraken.aura.core.design.TopBar
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.bounceScroll
import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.core.util.PhoneFormat
import dev.shiraken.aura.data.CallReminders
import java.text.DateFormat
import java.util.Date

/** "Remind me to call" time picker: a few ready-made times. */
@Composable
fun ReminderSheet(number: String, name: String?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val presets = remember { CallReminders.presets() }
    val who = name ?: PhoneFormat.format(context, number)
    AuraSheet(onDismiss = onDismiss, title = "Remind me to call $who") { dismiss ->
        presets.forEach { (label, at) ->
            SettingRow(label, subtitle = whenText(at), icon = AuraIcons.Bell, onClick = {
                CallReminders.schedule(context, number, name, at)
                Toast.makeText(context, "I'll remind you ${whenText(at)}", Toast.LENGTH_SHORT).show()
                dismiss()
            })
        }
    }
}

private fun whenText(at: Long): String {
    val today = java.util.Calendar.getInstance()
    val then = java.util.Calendar.getInstance().apply { timeInMillis = at }
    val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at))
    return when {
        today.get(java.util.Calendar.DAY_OF_YEAR) == then.get(java.util.Calendar.DAY_OF_YEAR) &&
            today.get(java.util.Calendar.YEAR) == then.get(java.util.Calendar.YEAR) -> "at $time"
        else -> "tomorrow at $time"
    }
}

/** Upcoming call reminders, with a way to cancel each. */
@Composable
fun RemindersScreen(onBack: () -> Unit) {
    val c = Aura.colors
    val context = LocalContext.current
    val list by CallReminders.list.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(c.bg)) {
        TopBar("Call reminders", onBack = onBack)
        if (list.isEmpty()) {
            EmptyState(
                AuraIcons.Bell, "No reminders",
                "Long-press a call in Recents, or open a contact's ⋮ menu, and choose “Remind me to call”.",
                Modifier.padding(top = 60.dp),
            )
            return@Column
        }
        Column(Modifier.weight(1f).bounceScroll().verticalScroll(rememberScrollState(), flingBehavior = glideFling()).padding(bottom = 32.dp)) {
            Txt(
                "You'll get a notification with a Call button at each time.",
                style = Aura.type.caption, color = c.textMuted,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                list.forEachIndexed { i, r ->
                    if (i > 0) Divider(inset = 68.dp)
                    SettingRow(
                        r.name ?: PhoneFormat.format(context, r.number),
                        subtitle = whenText(r.at).replaceFirstChar { it.uppercase() },
                        icon = AuraIcons.Bell,
                        trailing = {
                            IconButton(AuraIcons.Close, onClick = { CallReminders.cancel(context, r.id) }, tint = c.textMuted, size = 36.dp, iconSize = 18.dp, description = "Cancel reminder")
                        },
                    )
                }
            }
        }
    }
}
