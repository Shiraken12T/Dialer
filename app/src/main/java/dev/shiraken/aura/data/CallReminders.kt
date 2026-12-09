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
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.shiraken.aura.BuildConfig
import dev.shiraken.aura.MainActivity
import dev.shiraken.aura.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

@Immutable
data class Reminder(val id: Int, val number: String, val name: String?, val at: Long)

/**
 * "Remind me to call" — alarms that post a notification with Call and Snooze buttons. Kept in
 * private storage and re-armed after a reboot.
 */
object CallReminders {
    private const val PREFS = "call_reminders"
    private const val CHANNEL = "call_reminders"
    private lateinit var prefs: SharedPreferences
    private val _list = MutableStateFlow<List<Reminder>>(emptyList())
    val list: StateFlow<List<Reminder>> = _list

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _list.value = load()
    }

    /** Ready-made times: label to time in millis. */
    fun presets(now: Long = System.currentTimeMillis()): List<Pair<String, Long>> = buildList {
        add("In 30 minutes" to now + 30 * 60_000L)
        add("In 1 hour" to now + 60 * 60_000L)
        add("In 3 hours" to now + 3 * 60 * 60_000L)
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val evening = (cal.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 20); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        if (evening.timeInMillis - now > 30 * 60_000L) add("This evening, 8 PM" to evening.timeInMillis)
        val morning = (cal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        add("Tomorrow morning, 9 AM" to morning.timeInMillis)
    }

    fun schedule(context: Context, number: String, name: String?, at: Long): Reminder {
        init(context)
        val r = Reminder((System.nanoTime() and 0x3fffffff).toInt(), number, name, at)
        // One reminder per number: a new one replaces the old.
        val old = _list.value.filter { it.number == number }
        old.forEach { arm(context, it, cancel = true) }
        _list.value = (_list.value - old.toSet() + r).sortedBy { it.at }
        save()
        arm(context, r)
        return r
    }

    fun cancel(context: Context, id: Int) {
        init(context)
        _list.value.firstOrNull { it.id == id }?.let { arm(context, it, cancel = true) }
        _list.value = _list.value.filterNot { it.id == id }
        save()
        context.getSystemService(NotificationManager::class.java)?.cancel(id)
    }

    fun rescheduleAll(context: Context) {
        init(context)
        _list.value.forEach { arm(context, it) }
    }

    private fun arm(context: Context, r: Reminder, cancel: Boolean = false) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context, r.id,
            Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.FIRE).putExtra(ReminderReceiver.EXTRA_ID, r.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (cancel) { am.cancel(pi); return }
        // A one-minute window needs no exact-alarm permission and is plenty for "call them back".
        am.setWindow(AlarmManager.RTC_WAKEUP, maxOf(r.at, System.currentTimeMillis() + 5_000), 60_000L, pi)
    }

    @SuppressLint("MissingPermission")
    internal fun fire(context: Context, id: Int) {
        init(context)
        val r = _list.value.firstOrNull { it.id == id } ?: return
        _list.value = _list.value.filterNot { it.id == id }
        save()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Call reminders", NotificationManager.IMPORTANCE_HIGH))
        val who = r.name ?: dev.shiraken.aura.core.util.PhoneFormat.format(context, r.number)
        val tel = Uri.fromParts("tel", r.number, null)
        // Tap: open the dial pad with the number. Call: place it straight away (full build).
        val open = PendingIntent.getActivity(
            context, r.id, Intent(context, MainActivity::class.java).setAction(Intent.ACTION_DIAL).setData(tel),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val call = if (BuildConfig.DEMO) open else PendingIntent.getActivity(
            context, r.id + 1, Intent(Intent.ACTION_CALL, tel),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val snooze = PendingIntent.getBroadcast(
            context, r.id + 2,
            Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.SNOOZE)
                .putExtra(ReminderReceiver.EXTRA_ID, r.id).putExtra(ReminderReceiver.EXTRA_NUMBER, r.number).putExtra(ReminderReceiver.EXTRA_NAME, r.name),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle("Call $who")
            .setContentText("You asked to be reminded")
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(0, "Call", call)
            .addAction(0, "In 1 hour", snooze)
            .build()
        nm.notify(r.id, n)
    }

    private fun save() {
        val arr = JSONArray()
        _list.value.forEach { arr.put(JSONObject().put("id", it.id).put("n", it.number).put("name", it.name ?: "").put("at", it.at)) }
        prefs.edit().putString("list", arr.toString()).apply()
    }

    private fun load(): List<Reminder> = runCatching {
        val arr = JSONArray(prefs.getString("list", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Reminder(o.getInt("id"), o.getString("n"), o.optString("name").ifBlank { null }, o.getLong("at"))
        }
    }.getOrDefault(emptyList())
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            FIRE -> CallReminders.fire(context, intent.getIntExtra(EXTRA_ID, 0))
            SNOOZE -> {
                context.getSystemService(NotificationManager::class.java)?.cancel(intent.getIntExtra(EXTRA_ID, 0))
                val number = intent.getStringExtra(EXTRA_NUMBER) ?: return
                CallReminders.schedule(context, number, intent.getStringExtra(EXTRA_NAME), System.currentTimeMillis() + 60 * 60_000L)
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> CallReminders.rescheduleAll(context)
        }
    }

    companion object {
        const val FIRE = "dev.shiraken.aura.REMINDER_FIRE"
        const val SNOOZE = "dev.shiraken.aura.REMINDER_SNOOZE"
        const val EXTRA_ID = "id"
        const val EXTRA_NUMBER = "number"
        const val EXTRA_NAME = "name"
    }
}
