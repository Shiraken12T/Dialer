package dev.shiraken.aura.telecom

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.ContactsContract
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.shiraken.aura.container
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.AuraSheet
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.IconButton
import dev.shiraken.aura.core.design.SettingRow
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.data.SpamList
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// -------------------------------------------------------------------------------------------------
// Switch to WhatsApp
// -------------------------------------------------------------------------------------------------

/**
 * Ends the phone call, then starts a WhatsApp voice call to the same person. WhatsApp only offers
 * a direct "voice call" action for people saved in contacts who use WhatsApp; for anyone else the
 * chat opens, one tap from WhatsApp's own call button.
 */
fun switchToWhatsApp(context: Context, call: CallUi) {
    val number = call.number
    val voip = whatsAppVoipIntent(context, number)
    if (voip == null && !SocialActionsCompat.hasWhatsApp(context)) {
        Toast.makeText(context, "WhatsApp isn't installed", Toast.LENGTH_SHORT).show()
        return
    }
    CallManager.hangup(call.id)
    // Give the phone line a moment to close so WhatsApp can take the microphone.
    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
        openOutsideCall(context) {
            val ok = voip?.let { runCatching { context.startActivity(it) }.isSuccess } ?: false
            if (!ok) {
                Toast.makeText(context, "Opening the chat: tap the call button in WhatsApp", Toast.LENGTH_LONG).show()
                dev.shiraken.aura.data.SocialActions.openWhatsApp(context, number)
            }
        }
    }, 700)
}

/** WhatsApp's own "Voice call" contact row for [number], if WhatsApp synced one. */
private fun whatsAppVoipIntent(context: Context, number: String): Intent? {
    if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
    val key = number.filter(Char::isDigit).takeLast(9).takeIf { it.length >= 6 } ?: return null
    val mimes = listOf(
        "vnd.android.cursor.item/vnd.com.whatsapp.voip.call" to "com.whatsapp",
        "vnd.android.cursor.item/vnd.com.whatsapp.w4b.voip.call" to "com.whatsapp.w4b",
    )
    return runCatching {
        context.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data._ID, ContactsContract.Data.DATA1, ContactsContract.Data.MIMETYPE),
            "${ContactsContract.Data.MIMETYPE} IN (?, ?)",
            mimes.map { it.first }.toTypedArray(),
            null,
        )?.use { cur ->
            while (cur.moveToNext()) {
                val jid = cur.getString(1).orEmpty().substringBefore('@').filter(Char::isDigit)
                if (!jid.endsWith(key)) continue
                val mime = cur.getString(2)
                val pkg = mimes.first { it.first == mime }.second
                return@use Intent(Intent.ACTION_VIEW)
                    .setDataAndType(ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, cur.getLong(0)), mime)
                    .setPackage(pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            null
        }
    }.getOrNull()
}

private object SocialActionsCompat {
    fun hasWhatsApp(context: Context): Boolean = listOf("com.whatsapp", "com.whatsapp.w4b").any {
        runCatching { context.packageManager.getPackageInfo(it, 0) }.isSuccess
    }
}

/** Runs [open] once the lock screen is out of the way (the call screen can show over it). */
fun openOutsideCall(context: Context, open: () -> Unit) {
    val activity = context as? android.app.Activity
    val km = context.getSystemService(android.app.KeyguardManager::class.java)
    if (activity != null && km?.isKeyguardLocked == true) {
        km.requestDismissKeyguard(activity, object : android.app.KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { open() }
        })
    } else open()
}

// -------------------------------------------------------------------------------------------------
// Block / report spam
// -------------------------------------------------------------------------------------------------

@Composable
fun BlockSheet(call: CallUi, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val c = Aura.colors
    val scope = rememberCoroutineScope()
    val canAct = call.number.isNotBlank() && !call.isConference
    AuraSheet(onDismiss = onDismiss, title = call.title) { dismiss ->
        if (!canAct) {
            Txt("This call has no number to block.", style = Aura.type.body, color = c.textMuted, modifier = Modifier.padding(20.dp))
            return@AuraSheet
        }
        SettingRow("Block and hang up", subtitle = "They won't be able to call or text you", icon = AuraIcons.Block, iconTint = c.danger, onClick = {
            scope.launch {
                val ok = context.container.blocked.block(call.number)
                Toast.makeText(context, if (ok) "Blocked" else "Couldn't block this number", Toast.LENGTH_SHORT).show()
            }
            CallManager.hangup(call.id)
            dismiss()
        })
        SettingRow("Report spam and hang up", subtitle = "Future calls from this number get a spam warning", icon = AuraIcons.Shield, iconTint = c.warning, onClick = {
            SpamList.report(call.number, true)
            CallManager.hangup(call.id)
            Toast.makeText(context, "Reported as spam", Toast.LENGTH_SHORT).show()
            dismiss()
        })
        if (SpamList.isSpam(call.number)) {
            SettingRow("Not spam", icon = AuraIcons.Check, onClick = { SpamList.report(call.number, false); dismiss() })
        }
    }
}

// -------------------------------------------------------------------------------------------------
// Carrier video (ViLTE)
// -------------------------------------------------------------------------------------------------

fun hasCamera(context: Context): Boolean = context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

/** The other person full screen, you in a small corner window, while video is on. */
@Composable
fun VideoLayer(call: CallUi, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val vc = remember(call.id, call.isVideo) { CallManager.videoCallOf(call.id) } ?: return
    var front by remember { mutableStateOf(true) }
    val cameraId = remember(front) { cameraFacing(context, front) }
    DisposableEffect(vc, cameraId) {
        runCatching { vc.setCamera(cameraId) }
        onDispose { }
    }
    DisposableEffect(vc) {
        onDispose {
            runCatching { vc.setCamera(null); vc.setPreviewSurface(null); vc.setDisplaySurface(null) }
        }
    }
    Box(modifier.fillMaxSize().background(Color.Black)) {
        SurfaceView { s -> runCatching { vc.setDisplaySurface(s) } }
        Box(
            Modifier
                .statusBarsPadding()
                .padding(top = 64.dp, end = 16.dp)
                .align(Alignment.TopEnd)
                .size(width = 108.dp, height = 156.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color.DarkGray),
        ) {
            SurfaceView { s -> runCatching { vc.setPreviewSurface(s) } }
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .pointerInput(Unit) { detectTapGestures { front = !front } },
                contentAlignment = Alignment.Center,
            ) { Icon(AuraIcons.Rotate, tint = Color.White, size = 16.dp) }
        }
    }
}

@Composable
private fun SurfaceView(onSurface: (Surface?) -> Unit) {
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    var surface: Surface? = null
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                        surface = Surface(st).also(onSurface)
                    }
                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = Unit
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        onSurface(null); surface?.release(); surface = null
                        return true
                    }
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}

private fun cameraFacing(context: Context, front: Boolean): String? = runCatching {
    val cm = context.getSystemService(CameraManager::class.java) ?: return null
    val want = if (front) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
    cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == want }
        ?: cm.cameraIdList.firstOrNull()
}.getOrNull()
