package dev.shiraken.aura.telecom

import android.app.NotificationManager
import android.content.Context
import android.os.Build

/**
 * The phone's own live call surface, when it has one that picks up a dialer's ongoing-call
 * notification (Aura posts a promoted CallStyle notification for every call). In that mode Aura
 * draws no pill of its own and lets the system show the call.
 */
object SystemIsland {
    @Volatile private var cached: String? = null
    @Volatile private var checked = false

    /** Display name of the system call island, or null when this phone has none we know of. */
    fun name(context: Context): String? {
        if (checked) return cached
        cached = detect(context)
        checked = true
        return cached
    }

    private fun detect(context: Context): String? {
        val sdk = Build.VERSION.SDK_INT
        val maker = Build.MANUFACTURER.lowercase()
        // Android 16: promoted ongoing notifications become Live Updates (status-bar call chip).
        if (sdk >= 36 && canPostPromoted(context)) return "Live Updates"
        return when {
            // OxygenOS / ColorOS / realme UI 15: Live Alerts (Fluid Cloud) show ongoing calls.
            sdk >= 35 && maker in setOf("oneplus", "oppo", "realme") -> "Live Alerts"
            // HyperOS: the Dynamic Island-style focus area shows ongoing calls.
            maker in setOf("xiaomi", "redmi", "poco") && prop("ro.mi.os.version.name").isNotBlank() -> "HyperIsland"
            // Motorola (Hello UI / My UX) stays close to stock Android: its system UI shows the
            // ongoing call as a chip in the status bar, which a CallStyle ongoing notification drives.
            maker == "motorola" && sdk >= 31 -> "Motorola call chip"
            else -> null
        }
    }

    private fun canPostPromoted(context: Context): Boolean = runCatching {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.javaClass.getMethod("canPostPromotedNotifications").invoke(nm) as Boolean
    }.getOrDefault(false)

    @Suppress("PrivateApi")
    private fun prop(key: String): String = runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, key) as String
    }.getOrDefault("")
}
