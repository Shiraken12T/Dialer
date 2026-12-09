package dev.shiraken.aura.data

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.compose.runtime.Immutable

/**
 * Social networks a contact can carry a handle for. Stored in the system contacts provider as
 * IM rows with a custom protocol named [label], so other contact apps still show them as text.
 */
enum class SocialNetwork(
    val label: String,
    val badge: String,
    val color: Long,
    val packageName: String,
    val hint: String,
    private val url: (String) -> String,
) {
    INSTAGRAM("Instagram", "IG", 0xFFE1306C, "com.instagram.android", "username", { "https://instagram.com/_u/$it" }),
    WHATSAPP_ID("WhatsApp", "WA", 0xFF25D366, "com.whatsapp", "phone with country code", { "https://wa.me/${it.filter(Char::isDigit)}" }),
    DISCORD("Discord", "D", 0xFF5865F2, "com.discord", "username or user ID", { "https://discord.com/users/$it" }),
    X("X", "X", 0xFF16181C, "com.twitter.android", "username", { "https://x.com/$it" }),
    TELEGRAM("Telegram", "TG", 0xFF29A9EB, "org.telegram.messenger", "username", { "https://t.me/$it" }),
    SNAPCHAT("Snapchat", "S", 0xFFF7D600, "com.snapchat.android", "username", { "https://www.snapchat.com/add/$it" }),
    THREADS("Threads", "@", 0xFF101010, "com.instagram.barcelona", "username", { "https://www.threads.net/@$it" }),
    TIKTOK("TikTok", "TT", 0xFF111111, "com.zhiliaoapp.musically", "username", { "https://www.tiktok.com/@$it" }),
    YOUTUBE("YouTube", "YT", 0xFFFF0000, "com.google.android.youtube", "handle", { "https://www.youtube.com/@$it" }),
    LINKEDIN("LinkedIn", "in", 0xFF0A66C2, "com.linkedin.android", "profile name", { "https://www.linkedin.com/in/$it" }),
    FACEBOOK("Facebook", "f", 0xFF1877F2, "com.facebook.katana", "username", { "https://www.facebook.com/$it" }),
    GITHUB("GitHub", "GH", 0xFF24292F, "com.github.android", "username", { "https://github.com/$it" }),
    REDDIT("Reddit", "r/", 0xFFFF4500, "com.reddit.frontpage", "username", { "https://www.reddit.com/user/$it" }),
    ;

    /** Black text reads better on the light badges. */
    val darkGlyph: Boolean get() = this == SNAPCHAT

    fun urlFor(handle: String): String = url(handle)

    /** Discord profiles can only be deep-linked by numeric user ID. */
    fun canDeepLink(handle: String): Boolean = this != DISCORD || handle.all(Char::isDigit)

    companion object {
        fun fromLabel(label: String?): SocialNetwork? = entries.firstOrNull { it.label.equals(label?.trim(), ignoreCase = true) }

        /** Accepts "@name", "name" or a pasted profile URL and returns the bare handle. */
        fun cleanHandle(raw: String): String {
            var h = raw.trim()
            if (h.startsWith("http", ignoreCase = true) || h.contains(".com/") || h.contains(".me/") || h.contains(".net/")) {
                h = h.substringBefore('?').trimEnd('/').substringAfterLast('/')
            }
            return h.removePrefix("@").removePrefix("_u/").trim()
        }
    }
}

@Immutable
data class SocialProfile(val network: SocialNetwork, val handle: String)

@Immutable
data class CustomField(val label: String, val value: String)

/** A row another app (WhatsApp, Telegram, Signal…) attached to this contact through its sync account. */
@Immutable
data class ConnectedAction(
    val dataId: Long,
    val mimeType: String,
    val packageName: String?,
    val appName: String,
    val summary: String,
    val detail: String,
)

/** Mimetype for free-form "label: value" fields this app stores on a contact. */
const val CUSTOM_FIELD_MIME = "vnd.android.cursor.item/vnd.dev.shiraken.aura.custom"

object SocialActions {
    fun isInstalled(context: Context, pkg: String): Boolean = runCatching {
        context.packageManager.getPackageInfo(pkg, 0); true
    }.getOrDefault(false)

    /** Opens the profile in the network's app when installed, else in the browser. */
    fun open(context: Context, profile: SocialProfile) {
        val n = profile.network
        val handle = profile.handle
        if (n == SocialNetwork.WHATSAPP_ID) return openMessenger(context, n, handle)
        if (!n.canDeepLink(handle)) {
            // Discord usernames have no public profile URL: copy it and open Discord to search.
            copy(context, handle, "${n.label} username copied — paste it in search")
            val launch = context.packageManager.getLaunchIntentForPackage(n.packageName)
            if (launch != null) start(context, launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        val uri = Uri.parse(n.urlFor(handle))
        val inApp = Intent(Intent.ACTION_VIEW, uri).setPackage(n.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(inApp)
        } catch (_: ActivityNotFoundException) {
            start(context, Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Fires the action another app registered on the contact (e.g. "Message +1 555…" in WhatsApp). */
    fun open(context: Context, action: ConnectedAction) {
        val uri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, action.dataId)
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, action.mimeType).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ok = runCatching { context.startActivity(intent) }.isSuccess
        if (ok) return
        // WhatsApp's synced row didn't open: chat by the number it shows instead.
        val number = (action.summary + " " + action.detail).filter { it.isDigit() || it == '+' }
        if (action.packageName?.startsWith("com.whatsapp") == true && number.count(Char::isDigit) >= 6) openWhatsApp(context, number)
        else start(context, intent)
    }

    /** Fallback quick actions when no app has synced rows onto the contact. */
    fun messengerFallbacks(context: Context, number: String): List<Pair<SocialNetwork, String>> {
        val digits = number.filter(Char::isDigit)
        if (digits.length < 6) return emptyList()
        return buildList {
            if (isInstalled(context, "com.whatsapp") || isInstalled(context, "com.whatsapp.w4b")) add(SocialNetwork.WHATSAPP_ID to digits)
            if (isInstalled(context, "org.telegram.messenger")) add(SocialNetwork.TELEGRAM to "+$digits")
        }
    }

    fun openMessenger(context: Context, network: SocialNetwork, value: String) {
        if (network == SocialNetwork.WHATSAPP_ID) return openWhatsApp(context, value)
        val pkg = when {
            network == SocialNetwork.WHATSAPP_ID && !isInstalled(context, "com.whatsapp") -> "com.whatsapp.w4b"
            else -> network.packageName
        }
        val uri = Uri.parse(network.urlFor(value))
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            start(context, Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /**
     * Opens a WhatsApp chat with a number. Uses WhatsApp's own send link (which the app always
     * handles) with the full international number; falls back to wa.me in the browser.
     */
    fun openWhatsApp(context: Context, number: String) {
        val digits = dev.shiraken.aura.core.util.PhoneFormat.international(context, number)
        if (digits.length < 6) {
            Toast.makeText(context, "Not a valid WhatsApp number", Toast.LENGTH_SHORT).show()
            return
        }
        val pkgs = listOf("com.whatsapp", "com.whatsapp.w4b").filter { isInstalled(context, it) }
        val direct = Uri.parse("whatsapp://send?phone=$digits")
        for (pkg in pkgs) {
            val ok = runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, direct).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
            if (ok) return
        }
        start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun appIcon(context: Context, pkg: String?): android.graphics.drawable.Drawable? =
        pkg?.let { runCatching { context.packageManager.getApplicationIcon(it) }.getOrNull() }

    fun appLabel(context: Context, pkg: String): String? = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, PackageManager.GET_META_DATA)).toString()
    }.getOrNull()

    fun copy(context: Context, text: String, toast: String = "Copied") {
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("text", text))
        Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
    }

    private fun start(context: Context, intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No app can open this", Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(context, "That app didn't allow this", Toast.LENGTH_SHORT).show()
        }
    }
}
