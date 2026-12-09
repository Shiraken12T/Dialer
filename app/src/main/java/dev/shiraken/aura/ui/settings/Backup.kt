package dev.shiraken.aura.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.shiraken.aura.BuildConfig
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraButton
import dev.shiraken.aura.core.design.AuraDialog
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.AuraSwitch
import dev.shiraken.aura.core.design.ButtonStyle
import dev.shiraken.aura.core.design.Card
import dev.shiraken.aura.core.design.Chip
import dev.shiraken.aura.core.design.Divider
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.SectionLabel
import dev.shiraken.aura.core.design.SettingRow
import dev.shiraken.aura.core.design.TopBar
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.bounceScroll
import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.data.BackupCard
import dev.shiraken.aura.data.ContactBackup
import dev.shiraken.aura.data.Settings
import dev.shiraken.aura.ui.AppViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BackupScreen(vm: AppViewModel, settings: Settings, onBack: () -> Unit) {
    val c = Aura.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf(0f) }
    var message by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<List<BackupCard>?>(null) }
    var target by remember { mutableStateOf<String?>(null) }
    val accounts by produceState(emptyList<String>()) { value = ContactBackup.googleAccounts(context) }

    fun backupTo(uri: Uri) {
        busy = "Backing up…"; progress = 0f; message = null
        scope.launch {
            val result = runCatching { ContactBackup.export(context, uri) { progress = it } }
            busy = null
            val count = result.getOrNull()
            message = when {
                count == null -> "Backup failed. Try saving to a different place."
                count == 0 -> "There are no contacts to back up."
                else -> "Saved $count contacts."
            }
            if (count != null && count > 0) vm.updateSettings { it.copy(backupUri = uri.toString(), backupAt = System.currentTimeMillis(), backupCount = count) }
        }
    }

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-vcard")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        // Keep access so the same file can be refreshed automatically later.
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        backupTo(uri)
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        message = null
        busy = "Reading backup…"; progress = 0f
        scope.launch {
            val cards = runCatching { ContactBackup.read(context, uri) }.getOrNull()
            busy = null
            if (cards.isNullOrEmpty()) message = "No contacts found in that file. Pick a .vcf file."
            else pending = cards
        }
    }
    val newBackup = { create.launch("aura-contacts-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())}.vcf") }

    Column(Modifier.fillMaxSize().background(c.bg)) {
        TopBar("Backup & restore", onBack = onBack)
        Column(
            Modifier.weight(1f).bounceScroll().verticalScroll(rememberScrollState(), flingBehavior = glideFling())
                .navigationBarsPadding().padding(bottom = 32.dp),
        ) {
            Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(c.accentSoft), contentAlignment = Alignment.Center) {
                        Icon(AuraIcons.Import, tint = c.accent, size = 30.dp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Txt("Back up to Google Drive", style = Aura.type.subtitle)
                    Txt(
                        if (settings.backupAt == 0L) "Not backed up yet"
                        else "Last backup ${DateUtils.getRelativeTimeSpanString(settings.backupAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)} · ${settings.backupCount} contacts",
                        style = Aura.type.caption, color = c.textMuted, align = TextAlign.Center,
                    )
                    Spacer(Modifier.height(14.dp))
                    AuraButton("Back up now", onClick = { newBackup() }, enabled = busy == null)
                    Spacer(Modifier.height(8.dp))
                    AuraButton("Restore from backup", style = ButtonStyle.Tonal, onClick = { open.launch(arrayOf("text/x-vcard", "text/vcard", "text/directory", "application/octet-stream")) }, enabled = busy == null)
                    Spacer(Modifier.height(10.dp))
                    Txt("In the file screen, open the menu and choose Drive.", style = Aura.type.caption, color = c.textFaint, align = TextAlign.Center)
                    busy?.let {
                        val p by animateFloatAsState(progress, label = "backup")
                        Spacer(Modifier.height(14.dp))
                        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(c.surfaceHigh)) {
                            Box(Modifier.fillMaxWidth(p.coerceIn(0.03f, 1f)).fillMaxHeight().clip(CircleShape).background(c.accent))
                        }
                        Spacer(Modifier.height(6.dp))
                        Txt(it, style = Aura.type.caption, color = c.textMuted)
                    }
                    message?.let {
                        Spacer(Modifier.height(12.dp))
                        Txt(it, style = Aura.type.label, color = c.accent, align = TextAlign.Center)
                    }
                }
            }

            SectionLabel("Backup settings")
            Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                SettingRow(
                    "Keep backup up to date",
                    subtitle = if (settings.backupUri.isBlank()) "Back up once first" else "Refreshes daily when you open Dialer",
                    icon = AuraIcons.Rotate,
                    trailing = {
                        AuraSwitch(settings.backupAuto && settings.backupUri.isNotBlank(), { v ->
                            if (settings.backupUri.isBlank()) newBackup()
                            vm.updateSettings { it.copy(backupAuto = v) }
                        })
                    },
                )
                if (settings.backupUri.isNotBlank()) {
                    Divider(inset = 68.dp)
                    val name by produceState("Backup file", settings.backupUri) { value = fileName(context, settings.backupUri) }
                    SettingRow("Backup file", subtitle = name, icon = AuraIcons.Note, onClick = { newBackup() },
                        trailing = { Txt("Change", style = Aura.type.label, color = c.accent) })
                }
            }

            SectionLabel("Google sync")
            Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                if (BuildConfig.DEMO) {
                    SettingRow("Not part of the demo", subtitle = "The full app lists your Google accounts here", icon = AuraIcons.Info)
                } else {
                    accounts.forEach { account ->
                        SettingRow(account, subtitle = "Contacts sync with Google", icon = AuraIcons.User, onClick = { openSyncSettings(context, android.provider.Settings.ACTION_SYNC_SETTINGS) })
                        Divider(inset = 68.dp)
                    }
                    SettingRow("Sync settings", subtitle = "Turn Google contact sync on or off", icon = AuraIcons.Sliders,
                        onClick = { openSyncSettings(context, android.provider.Settings.ACTION_SYNC_SETTINGS) })
                    Divider(inset = 68.dp)
                    SettingRow("Add Google account", icon = AuraIcons.Plus, onClick = { openSyncSettings(context, android.provider.Settings.ACTION_ADD_ACCOUNT) })
                }
            }
        }
    }

    pending?.let { cards ->
        AuraDialog(
            title = "Restore ${cards.size} contacts?",
            onDismiss = { pending = null },
            confirmText = "Restore",
            onConfirm = {
                pending = null
                busy = "Restoring…"; progress = 0f
                scope.launch {
                    val r = runCatching { ContactBackup.restore(context, cards, target) { progress = it } }.getOrNull()
                    busy = null
                    message = if (r == null) "Restore failed." else buildString {
                        append("Added ${r.added}")
                        if (r.skipped > 0) append(" · ${r.skipped} already there")
                        if (r.failed > 0) append(" · ${r.failed} failed")
                    }
                }
            },
        ) {
            Txt("Contacts you already have are skipped. Nothing is deleted.", style = Aura.type.body, color = c.textMuted)
            if (accounts.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Txt("Save into", style = Aura.type.label, color = c.textMuted)
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row { Chip("This phone only", selected = target == null, onClick = { target = null }) }
                    accounts.forEach { a -> Row { Chip(a, selected = target == a, onClick = { target = a }) } }
                }
            }
        }
    }
}

private fun openSyncSettings(context: Context, action: String) {
    val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (action == android.provider.Settings.ACTION_ADD_ACCOUNT) intent.putExtra(android.provider.Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google"))
    runCatching { context.startActivity(intent) }
}

private fun fileName(context: Context, uri: String): String = runCatching {
    context.contentResolver.query(Uri.parse(uri), arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
}.getOrNull() ?: "Backup file"
