package dev.shiraken.aura.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/** How sure a warning is that a call is unwanted. */
enum class WarnLevel { SAFE, INFO, CAUTION, DANGER }

@Immutable
data class CallWarning(val level: WarnLevel, val text: String, val short: String = text)

/**
 * Offline caller checks: no number ever leaves the phone. Uses the numbers you reported as spam,
 * Indian TRAI number series, international callers, the network's caller-ID check and how often
 * an unknown number keeps calling. Plain Kotlin apart from [SpamList], so it's unit-tested.
 */
object SpamCheck {
    /**
     * @param homeIso this phone's country, e.g. "IN".
     * @param isContact the caller is saved in contacts (most checks are skipped for them).
     * @param spoofed the network says the caller ID failed verification.
     * @param callsToday calls from this number today, including this one.
     */
    fun check(
        number: String,
        homeIso: String,
        isContact: Boolean,
        reportedSpam: Boolean,
        spoofed: Boolean = false,
        callsToday: Int = 0,
    ): List<CallWarning> = buildList {
        if (reportedSpam) add(CallWarning(WarnLevel.DANGER, "You reported this number as spam", "Spam"))
        if (spoofed) add(CallWarning(WarnLevel.DANGER, "Caller ID may be faked", "Faked ID"))
        val n = number.filter { it.isDigit() || it == '+' }.let { if (it.startsWith("00")) "+" + it.drop(2) else it }
        if (n.count(Char::isDigit) < 3) {
            if (!isContact) add(CallWarning(WarnLevel.INFO, "Hidden number", "Hidden"))
            return@buildList
        }
        if (isContact) return@buildList
        val home = homeIso.uppercase()
        val homeCode = CODES[home]

        // Country of the caller, when the number carries a country code.
        val callerCode = if (n.startsWith("+")) codeOf(n.drop(1)) else null
        val international = n.startsWith("+") && homeCode != null && callerCode != homeCode
        if (international) {
            val country = callerCode?.let { c -> CODES.entries.firstOrNull { it.value == c }?.key }
                ?.let { Locale("", it).getDisplayCountry(Locale.ENGLISH) }
            add(CallWarning(WarnLevel.CAUTION, if (country != null) "International call from $country" else "International call", "International"))
        }

        // India: TRAI number series for businesses.
        if (home == "IN" && !international) {
            val national = when {
                n.startsWith("+91") -> n.drop(3)
                n.startsWith("0") -> n.drop(1)
                else -> n
            }
            when {
                national.startsWith("140") -> add(CallWarning(WarnLevel.CAUTION, "Telemarketing call", "Telemarketing"))
                national.startsWith("1600") -> add(CallWarning(WarnLevel.SAFE, "Bank or financial service", "Bank"))
                national.startsWith("160") -> add(CallWarning(WarnLevel.SAFE, "Registered business", "Business"))
            }
        }

        if (callsToday >= 3) add(CallWarning(WarnLevel.CAUTION, "Called you $callsToday times today", "Repeated calls"))
    }

    /** The most serious level among [warnings], or null when there are none. */
    fun worst(warnings: List<CallWarning>): WarnLevel? = warnings.maxOfOrNull { it.level }

    /** Longest country calling code [digits] starts with. */
    private fun codeOf(digits: String): String? =
        (4 downTo 1).asSequence().map { digits.take(it) }.firstOrNull { it in CODE_SET }

    private val CODES: Map<String, String> = mapOf(
        "IN" to "91", "US" to "1", "CA" to "1", "GB" to "44", "AU" to "61", "NZ" to "64", "IE" to "353",
        "PK" to "92", "BD" to "880", "LK" to "94", "NP" to "977", "BT" to "975", "MV" to "960", "AF" to "93",
        "AE" to "971", "SA" to "966", "QA" to "974", "KW" to "965", "OM" to "968", "BH" to "973", "IR" to "98",
        "IQ" to "964", "IL" to "972", "JO" to "962", "LB" to "961", "TR" to "90", "EG" to "20", "MA" to "212",
        "NG" to "234", "KE" to "254", "ZA" to "27", "GH" to "233", "ET" to "251", "TZ" to "255", "UG" to "256",
        "CN" to "86", "HK" to "852", "TW" to "886", "JP" to "81", "KR" to "82", "SG" to "65", "MY" to "60",
        "ID" to "62", "TH" to "66", "VN" to "84", "PH" to "63", "MM" to "95", "KH" to "855", "LA" to "856",
        "DE" to "49", "FR" to "33", "IT" to "39", "ES" to "34", "PT" to "351", "NL" to "31", "BE" to "32",
        "CH" to "41", "AT" to "43", "SE" to "46", "NO" to "47", "DK" to "45", "FI" to "358", "PL" to "48",
        "CZ" to "420", "RO" to "40", "HU" to "36", "GR" to "30", "UA" to "380", "RU" to "7", "BY" to "375",
        "BR" to "55", "MX" to "52", "AR" to "54", "CO" to "57", "CL" to "56", "PE" to "51", "VE" to "58",
        "CU" to "53", "JM" to "1876",
    )
    private val CODE_SET = CODES.values.toSet()
}

/** Numbers you reported as spam. Stored only on this phone. */
object SpamList {
    private const val PREFS = "spam_numbers"
    private lateinit var prefs: SharedPreferences
    private val _numbers = MutableStateFlow<Set<String>>(emptySet())
    /** Keys (last 9 digits) of reported numbers. */
    val numbers: StateFlow<Set<String>> = _numbers

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _numbers.value = prefs.getStringSet("keys", emptySet()).orEmpty().toSet()
    }

    fun keyOf(number: String): String = number.filter(Char::isDigit).takeLast(9)

    fun isSpam(number: String): Boolean {
        val k = keyOf(number)
        return k.length >= 5 && k in _numbers.value
    }

    fun report(number: String, spam: Boolean) {
        val k = keyOf(number)
        if (k.length < 5) return
        _numbers.value = if (spam) _numbers.value + k else _numbers.value - k
        prefs.edit().putStringSet("keys", _numbers.value).apply()
    }

    fun clear() {
        _numbers.value = emptySet()
        prefs.edit().remove("keys").apply()
    }
}
