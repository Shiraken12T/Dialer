package dev.shiraken.aura.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.shiraken.aura.BuildConfig
import dev.shiraken.aura.MainActivity
import dev.shiraken.aura.R
import dev.shiraken.aura.container
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * A notification at 9 AM on each contact's birthday, with Call and WhatsApp buttons. One daily
 * alarm checks the birthdays saved in Contacts; private contacts are skipped.
 */
object Birthdays {
    private const val PREFS = "birthdays"
    private const val CHANNEL = "birthdays"
    private const val ALARM_ID = 0x0B1D
    private const val HOUR = 9

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Turns the daily check on or off (mirrors the setting, so it survives a reboot). */
    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("enabled", enabled).apply()
        if (enabled) schedule(context) else alarm(context, cancel = true)
    }

    fun schedule(context: Context) {
        if (!prefs(context).getBoolean("enabled", true)) return
        alarm(context)
        // Opened after 9 AM on a day not yet checked (new install, phone was off): check now.
        val now = Calendar.getInstance()
        if (now.get(Calendar.HOUR_OF_DAY) >= HOUR && prefs(context).getString("lastDay", null) != dayKey(now)) {
            context.sendBroadcast(Intent(context, BirthdayReceiver::class.java).setAction(BirthdayReceiver.CHECK))
        }
    }

    private fun alarm(context: Context, cancel: Boolean = false) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context, ALARM_ID, Intent(context, BirthdayReceiver::class.java).setAction(BirthdayReceiver.CHECK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (cancel) { am.cancel(pi); return }
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, HOUR); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        am.setWindow(AlarmManager.RTC_WAKEUP, next.timeInMillis, 15 * 60_000L, pi)
    }

    private fun dayKey(c: Calendar) = "${c.get(Calendar.YEAR)}-${c.get(Calendar.DAY_OF_YEAR)}"

    /** Month (1–12) and day of a stored birthday, plus the year when known: "1994-04-12", "--04-12", "19940412". */
    internal fun parse(date: String): Triple<Int, Int, Int?>? {
        val s = date.trim()
        Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})").find(s)?.let { m ->
            val (y, mo, d) = m.destructured
            return Triple(mo.toInt(), d.toInt(), y.toInt().takeIf { it > 1900 })
        }
        Regex("^--(\\d{1,2})-(\\d{1,2})").find(s)?.let { m -> return Triple(m.groupValues[1].toInt(), m.groupValues[2].toInt(), null) }
        Regex("^(\\d{4})(\\d{2})(\\d{2})$").find(s)?.let { m ->
            val (y, mo, d) = m.destructured
            return Triple(mo.toInt(), d.toInt(), y.toInt().takeIf { it > 1900 })
        }
        return null
    }

    internal suspend fun check(context: Context) {
        val p = prefs(context)
        val today = Calendar.getInstance()
        alarm(context) // tomorrow's check
        if (!p.getBoolean("enabled", true) || p.getString("lastDay", null) == dayKey(today)) return
        p.edit().putString("lastDay", dayKey(today)).apply()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ContactMeta.init(context)
        val month = today.get(Calendar.MONTH) + 1
        val day = today.get(Calendar.DAY_OF_MONTH)
        val leapless = month == 2 && day == 28 && !java.util.GregorianCalendar().isLeapYear(today.get(Calendar.YEAR))
        context.container.contacts.birthdays().forEach { (c, date) ->
            val (m, d, year) = parse(date) ?: return@forEach
            // 29 February birthdays are remembered on the 28th in other years.
            val isToday = (m == month && d == day) || (leapless && m == 2 && d == 29)
            if (isToday && !ContactMeta.isPrivate(c)) notify(context, c, year?.let { today.get(Calendar.YEAR) - it })
        }
    }

    @SuppressLint("MissingPermission")
    private fun notify(context: Context, c: Contact, age: Int?) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Birthdays", NotificationManager.IMPORTANCE_DEFAULT))
        val id = (c.id % 100_000).toInt() + 50_000
        val number = c.primaryNumber
        val text = if (age != null && age in 1..120) "Turns $age today" else "It's their birthday today"
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle("🎂 ${c.name}'s birthday")
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
        if (number != null) {
            val tel = Uri.fromParts("tel", number, null)
            val open = PendingIntent.getActivity(
                context, id, Intent(context, MainActivity::class.java).setAction(Intent.ACTION_DIAL).setData(tel),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val call = if (BuildConfig.DEMO) open else PendingIntent.getActivity(
                context, id + 1, Intent(Intent.ACTION_CALL, tel), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.setContentIntent(open).addAction(0, "Call", call)
            if (SocialActions.isInstalled(context, "com.whatsapp") || SocialActions.isInstalled(context, "com.whatsapp.w4b")) {
                val digits = dev.shiraken.aura.core.util.PhoneFormat.international(context, number).filter(Char::isDigit)
                val wa = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits?text=" + Uri.encode("Happy birthday, ${c.name.substringBefore(' ')}! 🎉")))
                builder.addAction(0, "WhatsApp", PendingIntent.getActivity(context, id + 2, wa, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            }
        }
        nm.notify(id, builder.build())
    }
}

class BirthdayReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            CHECK -> {
                val pending = goAsync()
                val app = context.applicationContext
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try { runCatching { Birthdays.check(app) } } finally { pending.finish() }
                }
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> Birthdays.schedule(context)
        }
    }

    companion object {
        const val CHECK = "dev.shiraken.aura.BIRTHDAY_CHECK"
    }
}
