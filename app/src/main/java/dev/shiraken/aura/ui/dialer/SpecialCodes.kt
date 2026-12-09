package dev.shiraken.aura.ui.dialer

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.telephony.TelephonyManager
import android.widget.Toast

/**
 * Phone secret codes typed on the dial pad, handled the way the stock dialer does:
 *  - *#*#1234#*#* codes go to the system, which opens hidden menus (e.g. *#*#4636#*#* for phone
 *    info) and whatever the phone maker added. Only the default phone app may send these.
 *  - *#06# (IMEI) and *#07# (SAR): Android doesn't let non-system apps read these, so they open
 *    About phone, where the phone shows them.
 * Carrier codes such as *123# are not touched: they're dialled and the network replies.
 */
object SpecialCodes {
    private val systemCode = Regex("^\\*#\\*#(\\d+)#\\*#\\*$")

    enum class Kind { SYSTEM, IMEI, SAR }

    /** What [input] is, or null when it's a number or carrier code to dial normally. */
    fun kindOf(input: String): Kind? = when {
        systemCode.matches(input) -> Kind.SYSTEM
        input == "*#06#" -> Kind.IMEI
        input == "*#07#" -> Kind.SAR
        else -> null
    }

    /** Runs [input] if it's a special code. Returns true when handled (then don't dial it). */
    fun handle(context: Context, input: String, demo: Boolean): Boolean {
        val kind = kindOf(input) ?: return false
        if (demo) {
            toast(context, "Secret codes only work in the full app")
            return true
        }
        when (kind) {
            Kind.SYSTEM -> {
                val code = systemCode.find(input)!!.groupValues[1]
                val tm = context.getSystemService(TelephonyManager::class.java)
                val ok = runCatching { tm!!.sendDialerSpecialCode(code) }.isSuccess
                if (!ok) toast(context, "Set Dialer as the default phone app to use secret codes")
            }
            Kind.IMEI -> openAboutPhone(context, "Your IMEI is shown here, under About phone")
            Kind.SAR -> openAboutPhone(context, "SAR values are usually under About phone → Legal or Safety information")
        }
        return true
    }

    private fun openAboutPhone(context: Context, hint: String) {
        val ok = runCatching {
            context.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess || runCatching {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        toast(context, if (ok) hint else "Couldn't open Settings")
    }

    private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
}
