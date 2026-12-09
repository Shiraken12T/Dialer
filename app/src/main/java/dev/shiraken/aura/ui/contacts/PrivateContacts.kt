package dev.shiraken.aura.ui.contacts

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.EmptyState
import dev.shiraken.aura.core.design.TopBar
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.bounceScroll
import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.ui.AppViewModel

/**
 * Confirms it's the phone's owner (fingerprint, face or the screen lock) before showing private
 * contacts. A phone with no screen lock can't protect them, so it says so and opens anyway.
 */
object PrivateLock {
    /**
     * [fallback] gets the system "confirm your PIN / pattern" screen to launch when the
     * fingerprint prompt can't be shown on this phone.
     */
    fun unlock(activity: Activity, onUnlocked: () -> Unit, fallback: (Intent) -> Unit) {
        val km = activity.getSystemService(KeyguardManager::class.java)
        if (km?.isDeviceSecure != true) {
            Toast.makeText(activity, "Set a screen lock to protect private contacts", Toast.LENGTH_LONG).show()
            onUnlocked()
            return
        }
        fun pinScreen() {
            @Suppress("DEPRECATION")
            val intent = km.createConfirmDeviceCredentialIntent("Private contacts", "Confirm it's you")
            if (intent != null) fallback(intent)
            else Toast.makeText(activity, "Couldn't open the lock screen check", Toast.LENGTH_SHORT).show()
        }
        val builder = BiometricPrompt.Builder(activity)
            .setTitle("Private contacts")
            .setSubtitle("Confirm it's you")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        } else {
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
        }
        runCatching {
            builder.build().authenticate(
                CancellationSignal(), activity.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = onUnlocked()
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        // Cancelled by the user: do nothing. Not usable on this phone: use the PIN screen.
                        val cancelled = errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                            errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                        if (!cancelled) pinScreen()
                    }
                },
            )
        }.onFailure { pinScreen() }
    }
}

/** Contacts hidden from every list, search and the call history. Reached after [PrivateLock]. */
@Composable
fun PrivateContactsScreen(vm: AppViewModel, onOpen: (Long) -> Unit, onCall: (String) -> Unit, onBack: () -> Unit) {
    val c = Aura.colors
    val people by vm.privateContacts.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val code = settings?.privateCode ?: dev.shiraken.aura.data.DEFAULT_PRIVATE_CODE
    var editing by remember { mutableStateOf(false) }
    if (editing) SecretCodeDialog(code, onSave = { new -> vm.updateSettings { it.copy(privateCode = new) } }, onDismiss = { editing = false })
    Column(Modifier.fillMaxSize().background(c.bg)) {
        TopBar("Private contacts", onBack = onBack)
        dev.shiraken.aura.core.design.Card(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            dev.shiraken.aura.core.design.SettingRow(
                "Secret code",
                subtitle = if (dev.shiraken.aura.data.opensWhenTyped(code)) "Type $code on the dial pad to open this page" else "Type $code on the dial pad and press call to open this page",
                icon = AuraIcons.Hash,
                onClick = { editing = true },
                trailing = { dev.shiraken.aura.core.design.Icon(AuraIcons.Edit, tint = c.textFaint, size = 18.dp) },
            )
        }
        if (people.isEmpty()) {
            EmptyState(
                AuraIcons.Lock, "No private contacts",
                "Open a contact, tap ⋮ and choose “Make private”. They'll disappear from your lists, search and recents.",
                Modifier.padding(top = 60.dp),
            )
            return@Column
        }
        LazyColumn(Modifier.weight(1f).bounceScroll(), contentPadding = PaddingValues(bottom = 40.dp), flingBehavior = glideFling()) {
            item(key = "intro") {
                Txt(
                    "Hidden from Contacts, Favourites, search and Recents. Their calls still ring normally.",
                    style = Aura.type.caption, color = c.textMuted,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }
            items(people.sortedBy { it.sortKey }, key = { it.id }) { p ->
                ContactRow(p, onClick = { onOpen(p.id) }, onCall = p.primaryNumber?.let { n -> { onCall(n) } })
            }
        }
    }
}

/** Unlocks with the screen lock, then runs [then]. For entry points outside this file. */
@Composable
fun rememberPrivateUnlock(then: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val latest = androidx.compose.runtime.rememberUpdatedState(then)
    val pin = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { r -> if (r.resultCode == Activity.RESULT_OK) latest.value() }
    return {
        val activity = context.findActivity()
        if (activity == null) latest.value()
        else PrivateLock.unlock(activity, onUnlocked = { latest.value() }, fallback = { pin.launch(it) })
    }
}

private fun android.content.Context.findActivity(): Activity? {
    var c: android.content.Context? = this
    while (c is android.content.ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

@Composable
private fun SecretCodeDialog(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(current) }
    val valid = dev.shiraken.aura.data.isValidSecretCode(text)
    dev.shiraken.aura.core.design.AuraDialog(
        title = "Secret code",
        onDismiss = onDismiss,
        confirmText = "Save",
        onConfirm = { if (valid) { onSave(text); onDismiss() } },
    ) {
        dev.shiraken.aura.core.design.AuraTextField(
            text, { v -> text = v.filter { it.isDigit() || it == '*' || it == '#' }.take(20) }, "*#*#1234#*#*",
            leading = AuraIcons.Hash,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone),
        )
        Txt(
            when {
                !valid -> "Use 4 to 20 digits, * or #."
                dev.shiraken.aura.data.opensWhenTyped(text) -> "Opens private contacts as soon as you type it on the dial pad."
                else -> "Type it on the dial pad and press call. It won't place a call."
            },
            style = Aura.type.caption,
            color = if (valid) Aura.colors.textMuted else Aura.colors.danger,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
