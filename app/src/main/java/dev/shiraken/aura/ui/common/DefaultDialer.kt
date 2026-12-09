package dev.shiraken.aura.ui.common

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dev.shiraken.aura.telecom.TelecomHelper

/**
 * Asks to become the default phone app. Android silently refuses the request (no dialog) after an
 * earlier denial or when restricted settings blocked it, so a near-instant "no" falls back to the
 * system Default apps screen, where the user can pick Aura themselves.
 */
@Composable
fun rememberDefaultDialerRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val startedAt = remember { longArrayOf(0L) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val granted = TelecomHelper.isDefaultDialer(context)
        onResult(granted)
        if (!granted && System.currentTimeMillis() - startedAt[0] < 1500) openDefaultApps(context)
    }
    return {
        val intent = TelecomHelper.roleRequestIntent(context)
        if (intent == null) {
            openDefaultApps(context)
        } else {
            startedAt[0] = System.currentTimeMillis()
            runCatching { launcher.launch(intent) }.onFailure { openDefaultApps(context) }
        }
    }
}

fun openDefaultApps(context: Context) {
    Toast.makeText(context, "Tap “Phone app” and choose Aura Phone", Toast.LENGTH_LONG).show()
    val intents = listOf(
        Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
        Intent(Settings.ACTION_SETTINGS),
    )
    for (i in intents) {
        if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }
}
