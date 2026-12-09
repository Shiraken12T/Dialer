package dev.shiraken.aura.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.AuraSheet
import dev.shiraken.aura.core.design.SettingRow
import dev.shiraken.aura.core.util.PhoneFormat
import dev.shiraken.aura.telecom.TelecomHelper

/** Places calls, asking which SIM to use when the device has several and no default. */
@Stable
class Caller(private val context: Context) {
    var pendingNumber by mutableStateOf<String?>(null)
        internal set

    fun call(number: String) {
        val n = PhoneFormat.dialable(number)
        if (n.isBlank()) return
        if (dev.shiraken.aura.BuildConfig.DEMO) {
            dev.shiraken.aura.telecom.FakeCall.startOutgoing(context, n)
        } else if (TelecomHelper.needsSimChoice(context)) {
            pendingNumber = n
        } else if (!TelecomHelper.placeCall(context, n)) {
            // No CALL_PHONE permission or no telephony: hand off to the system.
            Actions.open(context, Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null)))
        }
    }
}

val LocalCaller = staticCompositionLocalOf<Caller> { error("Caller not provided") }

@Composable
fun CallerHost(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val caller = remember { Caller(context) }
    CompositionLocalProvider(LocalCaller provides caller) {
        content()
        val number = caller.pendingNumber
        if (number != null) {
            val sims = remember(number) { TelecomHelper.sims(context) }
            AuraSheet(onDismiss = { caller.pendingNumber = null }, title = "Call with") { dismiss ->
                sims.forEach { sim ->
                    SettingRow(
                        title = sim.label,
                        subtitle = PhoneFormat.format(context, number),
                        icon = AuraIcons.Sim,
                        iconTint = if (sim.slot == 0) Aura.colors.accent else Aura.colors.success,
                        onClick = {
                            TelecomHelper.placeCall(context, number, sim.handle)
                            dismiss()
                        },
                    )
                }
            }
        }
    }
}

object Actions {
    fun open(context: Context, intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No app can handle this", Toast.LENGTH_SHORT).show()
        }
    }

    fun sms(context: Context, number: String) = open(context, Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)))

    fun email(context: Context, address: String) = open(context, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$address")))

    fun video(context: Context, number: String) = if (dev.shiraken.aura.BuildConfig.DEMO) dev.shiraken.aura.telecom.FakeCall.startOutgoing(context, number) else open(
        context,
        Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null))
            .putExtra(android.telecom.TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE, android.telecom.VideoProfile.STATE_BIDIRECTIONAL),
    )

    fun web(context: Context, url: String) = open(context, Intent(Intent.ACTION_VIEW, Uri.parse(if (url.startsWith("http")) url else "https://$url")))

    fun map(context: Context, address: String) = open(context, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(address))))

    fun shareText(context: Context, text: String, title: String) = open(
        context,
        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), title),
    )

    fun shareVCard(context: Context, vcard: String, name: String) = open(
        context,
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("text/x-vcard").putExtra(Intent.EXTRA_TEXT, vcard).putExtra(Intent.EXTRA_SUBJECT, name),
            "Share contact",
        ),
    )

    fun copy(context: Context, label: String, text: String) {
        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
        cm?.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
        if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
    }

    /** Opens the system "add to existing / new contact" picker for a number. */
    fun addToExisting(context: Context, number: String) = open(
        context,
        Intent(Intent.ACTION_INSERT_OR_EDIT).setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE)
            .putExtra(ContactsContract.Intents.Insert.PHONE, number),
    )
}
