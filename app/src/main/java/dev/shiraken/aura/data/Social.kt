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
    THREADS("Threads", "@", 0xFF101010, "com.instagram.barcelona", "username", { "https://www.threads.com/@$it" }),
    TIKTOK("TikTok", "TT", 0xFF111111, "com.zhiliaoapp.musically", "username", { "https://www.tiktok.com/@$it" }),
    YOUTUBE("YouTube", "YT", 0xFFFF0000, "com.google.android.youtube", "handle", { "https://www.youtube.com/@$it" }),
    LINKEDIN("LinkedIn", "in", 0xFF0A66C2, "com.linkedin.android", "profile name", { "https://www.linkedin.com/in/$it" }),
    FACEBOOK("Facebook", "f", 0xFF1877F2, "com.facebook.katana", "username", { if (it.all(Char::isDigit)) "https://www.facebook.com/profile.php?id=$it" else "https://www.facebook.com/$it" }),
    GITHUB("GitHub", "GH", 0xFF24292F, "com.github.android", "username", { "https://github.com/$it" }),
    REDDIT("Reddit", "r/", 0xFFFF4500, "com.reddit.frontpage", "username", { "https://www.reddit.com/user/$it" }),
    ;

    /** Black text reads better on the light badges. */
    val darkGlyph: Boolean get() = this == SNAPCHAT

    fun urlFor(handle: String): String = url(handle)

    /** The app's own link, tried when it won't take the web link. */
    fun appLinkFor(handle: String): String? = when (this) {
        INSTAGRAM -> "instagram://user?username=$handle"
        X -> "twitter://user?screen_name=$handle"
        TELEGRAM -> if (handle.startsWith("+")) null else "tg://resolve?domain=$handle"
        SNAPCHAT -> "snapchat://add/$handle"
        FACEBOOK -> "fb://facewebmodal/f?href=" + Uri.encode(urlFor(handle))
        LINKEDIN -> "linkedin://in/$handle"
        else -> null
    }

    /** Discord profiles can only be deep-linked by numeric user ID. */
    fun canDeepLink(handle: String): Boolean = this != DISCORD || handle.all(Char::isDigit)

    companion object {
        fun fromLabel(label: String?): SocialNetwork? = entries.firstOrNull { it.label.equals(label?.trim(), ignoreCase = true) }

        /** Accepts "@name", "name" or a pasted profile URL and returns the bare handle. */
        fun cleanHandle(raw: String): String {
            var h = raw.trim()
            if (h.startsWith("http", ignoreCase = true) || h.contains(".com/") || h.contains(".me/") || h.contains(".net/")) {
                // Facebook profiles without a username: keep the numeric id.
                Regex("[?&]id=(\\d+)").find(h)?.let { return it.groupValues[1] }
                h = h.substringBefore('?').substringBefore('#').trimEnd('/').substringAfterLast('/')
            }
            return h.removePrefix("@").removePrefix("_u/").trim().trimEnd('/')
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
    /** The app's own id for the person, e.g. WhatsApp's "919876543210@s.whatsapp.net". */
    val raw: String = "",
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
        // Handles saved by other apps can still be links or "@name".
        val handle = if (n == SocialNetwork.WHATSAPP_ID) profile.handle.trim() else SocialNetwork.cleanHandle(profile.handle)
        if (handle.isBlank()) return
        if (n == SocialNetwork.WHATSAPP_ID) return openWhatsApp(context, handle, alreadyInternational = true)
        if (!n.canDeepLink(handle)) {
            // Discord usernames have no public profile URL: copy it and open Discord to search.
            copy(context, handle, "${n.label} username copied — paste it in search")
            val launch = context.packageManager.getLaunchIntentForPackage(n.packageName)
            if (launch != null) start(context, launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        openInApp(context, n, handle)
    }

    /** The network's app with the web link, then with its own link, then the browser. */
    private fun openInApp(context: Context, n: SocialNetwork, handle: String) {
        val web = Uri.parse(n.urlFor(handle))
        if (isInstalled(context, n.packageName)) {
            if (tryStart(context, Intent(Intent.ACTION_VIEW, web).setPackage(n.packageName))) return
            n.appLinkFor(handle)?.let { link ->
                if (tryStart(context, Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(n.packageName))) return
            }
        }
        start(context, Intent(Intent.ACTION_VIEW, web).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun tryStart(context: Context, intent: Intent): Boolean =
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    /** Fires the action another app registered on the contact (e.g. "Message +1 555…" in WhatsApp). */
    fun open(context: Context, action: ConnectedAction) {
        val isWhatsApp = action.packageName?.startsWith("com.whatsapp") == true || action.mimeType.contains(".whatsapp.")
        // WhatsApp's own id is the full international number ("919876543210@s.whatsapp.net").
        val waNumber = action.raw.substringBefore('@').takeIf { isWhatsApp && it.length >= 6 && it.all(Char::isDigit) }
        // "Message" rows: open the chat directly, which works on every WhatsApp version.
        if (waNumber != null && action.mimeType.endsWith(".profile")) {
            return openWhatsApp(context, waNumber, alreadyInternational = true, pkg = action.packageName)
        }
        val uri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, action.dataId)
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, action.mimeType)
        action.packageName?.let { pkg -> if (tryStart(context, Intent(intent).setPackage(pkg))) return }
        if (tryStart(context, intent)) return
        if (waNumber != null) openWhatsApp(context, waNumber, alreadyInternational = true, pkg = action.packageName)
        else start(context, intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Fallback quick actions when no app has synced rows onto the contact. */
    fun messengerFallbacks(context: Context, number: String): List<Pair<SocialNetwork, String>> {
        if (number.count(Char::isDigit) < 6) return emptyList()
        // Full international number, so the country code is never missing or doubled.
        val intl = dev.shiraken.aura.core.util.PhoneFormat.international(context, number)
        return buildList {
            if (isInstalled(context, "com.whatsapp") || isInstalled(context, "com.whatsapp.w4b")) add(SocialNetwork.WHATSAPP_ID to "+$intl")
            if (isInstalled(context, "org.telegram.messenger")) add(SocialNetwork.TELEGRAM to "+$intl")
        }
    }

    fun openMessenger(context: Context, network: SocialNetwork, value: String) {
        if (network == SocialNetwork.WHATSAPP_ID) return openWhatsApp(context, value, alreadyInternational = value.startsWith("+"))
        openInApp(context, network, value)
    }

    /**
     * Opens a WhatsApp chat with a number. Uses WhatsApp's own send link (which the app always
     * handles) with the full international number; falls back to wa.me in the browser.
     */
    fun openWhatsApp(context: Context, number: String, text: String? = null, alreadyInternational: Boolean = false, pkg: String? = null) {
        val clean = number.filter { it.isDigit() || it == '+' }
        // A number typed "with country code" (social field, WhatsApp's own id) must not get a second one.
        val digits = if (alreadyInternational && !clean.startsWith("0")) clean.trimStart('+')
        else dev.shiraken.aura.core.util.PhoneFormat.international(context, number)
        if (digits.length < 6) {
            Toast.makeText(context, "Not a valid WhatsApp number", Toast.LENGTH_SHORT).show()
            return
        }
        val pkgs = (listOfNotNull(pkg) + listOf("com.whatsapp", "com.whatsapp.w4b")).distinct().filter { isInstalled(context, it) }
        val msg = text?.takeIf { it.isNotBlank() }?.let { "&text=" + Uri.encode(it) }.orEmpty()
        // WhatsApp's own scheme first, then its api link (older and newer versions each accept one).
        val links = listOf("whatsapp://send?phone=$digits$msg", "https://api.whatsapp.com/send?phone=$digits$msg")
        for (p in pkgs) for (link in links) {
            if (tryStart(context, Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(p))) return
        }
        start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits" + (text?.takeIf { it.isNotBlank() }?.let { "?text=" + Uri.encode(it) }.orEmpty()))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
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
