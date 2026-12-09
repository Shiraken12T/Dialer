package dev.shiraken.aura.core.util

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import android.text.format.DateUtils
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object PhoneFormat {
    private var countryIso: String? = null

    /** This phone's country, e.g. "IN": network, then SIM, then the language setting. */
    fun iso(context: Context): String = countryIso ?: run {
        val tm = context.getSystemService(TelephonyManager::class.java)
        val c = (tm?.networkCountryIso?.takeIf { it.isNotBlank() } ?: tm?.simCountryIso?.takeIf { it.isNotBlank() }
            ?: Locale.getDefault().country).uppercase()
        countryIso = c
        c
    }

    fun format(context: Context, number: String?): String {
        if (number.isNullOrBlank()) return ""
        return PhoneNumberUtils.formatNumber(number, iso(context)) ?: number
    }

    fun normalize(number: String?): String = number?.filter { it.isDigit() || it == '+' } ?: ""

    /**
     * International digits without "+" (e.g. "919876543210"), adding this phone's country code
     * to numbers saved without one. Chat apps such as WhatsApp need the full number.
     */
    fun international(context: Context, number: String): String {
        val n = normalize(number)
        if (n.startsWith("+")) return n.drop(1)
        if (n.startsWith("00")) return n.drop(2)
        val e164 = runCatching { PhoneNumberUtils.formatNumberToE164(n, iso(context)) }.getOrNull()
        return (e164 ?: n).trimStart('+')
    }

    /** Loose equality: compares the trailing digits, which survives country-code differences. */
    fun same(a: String?, b: String?): Boolean {
        val x = normalize(a).trimStart('+')
        val y = normalize(b).trimStart('+')
        if (x.isEmpty() || y.isEmpty()) return false
        val n = minOf(x.length, y.length, 9)
        return x.takeLast(n) == y.takeLast(n)
    }

    /** Sanitises user input in the dial pad (keeps digits, +, *, #, comma and semicolon). */
    fun dialable(input: String): String = input.filter { it.isDigit() || it in "+*#,;" }
}

object T9 {
    private val map: Map<Char, Char> = buildMap {
        val groups = listOf("2" to "abc", "3" to "def", "4" to "ghi", "5" to "jkl", "6" to "mno", "7" to "pqrs", "8" to "tuv", "9" to "wxyz")
        groups.forEach { (d, letters) -> letters.forEach { put(it, d[0]) } }
    }

    fun keyFor(c: Char): Char? {
        val l = c.lowercaseChar()
        if (l.isDigit()) return l
        return map[stripAccent(l)]
    }

    private fun stripAccent(c: Char): Char = java.text.Normalizer.normalize(c.toString(), java.text.Normalizer.Form.NFD)
        .firstOrNull { it.isLetterOrDigit() } ?: c

    /**
     * Returns the [start, end) range in [name] that matches [digits] via T9, either at the start of
     * any word or as initials across words. Null when there is no match.
     */
    fun matchName(name: String, digits: String): IntRange? {
        if (digits.isEmpty()) return null
        val keys = name.map { keyFor(it) }
        // Prefix of any word
        var i = 0
        while (i < name.length) {
            val wordStart = i == 0 || !name[i - 1].isLetterOrDigit()
            if (wordStart && name[i].isLetterOrDigit()) {
                var j = 0
                var k = i
                while (j < digits.length && k < name.length) {
                    val key = keys[k]
                    if (key == null) { if (name[k] == ' ') { k++; continue } else break }
                    if (key != digits[j]) break
                    j++; k++
                }
                if (j == digits.length) return i until k
            }
            i++
        }
        return null
    }

    fun matchInitials(name: String, digits: String): Boolean {
        val initials = name.split(Regex("\\s+")).mapNotNull { w -> w.firstOrNull()?.let { keyFor(it) } }.joinToString("")
        return initials.startsWith(digits)
    }
}

object Format {
    fun duration(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun durationWords(seconds: Long): String = when {
        seconds <= 0 -> "0 sec"
        seconds < 60 -> "$seconds sec"
        seconds < 3600 -> "${seconds / 60} min ${seconds % 60} sec"
        else -> "${seconds / 3600} h ${(seconds % 3600) / 60} min"
    }

    fun time(context: Context, millis: Long): String =
        DateUtils.formatDateTime(context, millis, DateUtils.FORMAT_SHOW_TIME)

    fun dayHeader(millis: Long): String {
        val cal = Calendar.getInstance()
        val today = cal.apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val day = 24 * 60 * 60 * 1000L
        return when {
            millis >= today -> "Today"
            millis >= today - day -> "Yesterday"
            millis >= today - 6 * day -> SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(millis))
            else -> SimpleDateFormat("d MMMM yyyy", Locale.getDefault()).format(Date(millis))
        }
    }

    fun dayKey(millis: Long): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        return cal.get(Calendar.YEAR) * 1000L + cal.get(Calendar.DAY_OF_YEAR)
    }

    fun relative(context: Context, millis: Long): String =
        DateUtils.getRelativeTimeSpanString(millis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()

    fun fullDate(context: Context, millis: Long): String =
        DateUtils.formatDateTime(context, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL)
}

/** Dial pad DTMF tones and haptics. ToneGenerator is created lazily and released on demand. */
class KeyFeedback(private val context: Context) {
    private var tone: ToneGenerator? = null
    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
    }

    fun play(key: Char, sound: Boolean, haptic: Boolean) {
        if (haptic) tick()
        if (!sound) return
        val am = context.getSystemService(AudioManager::class.java)
        if (am?.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val t = toneFor(key) ?: return
        val gen = tone ?: runCatching { ToneGenerator(AudioManager.STREAM_DTMF, 70) }.getOrNull()?.also { tone = it } ?: return
        gen.startTone(t, 120)
    }

    fun tick() {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
    }

    fun release() {
        tone?.release()
        tone = null
    }

    private fun toneFor(c: Char): Int? = when (c) {
        '0' -> ToneGenerator.TONE_DTMF_0
        '1' -> ToneGenerator.TONE_DTMF_1
        '2' -> ToneGenerator.TONE_DTMF_2
        '3' -> ToneGenerator.TONE_DTMF_3
        '4' -> ToneGenerator.TONE_DTMF_4
        '5' -> ToneGenerator.TONE_DTMF_5
        '6' -> ToneGenerator.TONE_DTMF_6
        '7' -> ToneGenerator.TONE_DTMF_7
        '8' -> ToneGenerator.TONE_DTMF_8
        '9' -> ToneGenerator.TONE_DTMF_9
        '*' -> ToneGenerator.TONE_DTMF_S
        '#' -> ToneGenerator.TONE_DTMF_P
        else -> null
    }
}
