package dev.shiraken.aura.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Things Dialer remembers about a contact on this phone only. */
@Immutable
data class Meta(
    val tags: List<String> = emptyList(),
    /** Where / how you know them: "met at Riya's wedding", "plumber from the society group". */
    val howMet: String = "",
    /** Hidden from lists, search and recents until unlocked with the screen lock. */
    val private: Boolean = false,
) {
    val isEmpty: Boolean get() = tags.isEmpty() && howMet.isBlank() && !private
}

/**
 * Tags, "how you know them" and the private flag, keyed by the contact's lookup key (stable across
 * edits and merges, unlike its id). Stored only on this phone, never in the contacts provider, so
 * nothing syncs to Google or other apps.
 */
object ContactMeta {
    private const val PREFS = "contact_meta"
    private lateinit var prefs: SharedPreferences
    private val _all = MutableStateFlow<Map<String, Meta>>(emptyMap())
    val all: StateFlow<Map<String, Meta>> = _all

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _all.value = prefs.all.mapNotNull { (k, v) -> (v as? String)?.let { k to decode(it) } }.toMap()
    }

    fun keyOf(lookupKey: String, id: Long): String = lookupKey.ifBlank { "id:$id" }
    fun keyOf(c: Contact): String = keyOf(c.lookupKey, c.id)

    operator fun get(key: String): Meta = _all.value[key] ?: Meta()

    fun update(key: String, transform: (Meta) -> Meta) {
        val next = transform(get(key)).let { m -> m.copy(tags = m.tags.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }) }
        _all.value = if (next.isEmpty) _all.value - key else _all.value + (key to next)
        prefs.edit().apply { if (next.isEmpty) remove(key) else putString(key, encode(next)) }.apply()
    }

    fun setPrivate(key: String, private: Boolean) = update(key) { it.copy(private = private) }

    /** Every tag in use, most used first. */
    fun allTags(): List<String> = _all.value.values.flatMap { it.tags }
        .groupingBy { it }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
        .map { it.key }

    fun isPrivate(c: Contact): Boolean = get(keyOf(c)).private

    /** True when [c] has [query] in its tags or "how you know them". */
    fun matches(c: Contact, query: String): Boolean {
        if (query.isBlank()) return false
        val m = _all.value[keyOf(c)] ?: return false
        val q = query.trim().lowercase()
        return m.tags.any { it.lowercase().contains(q) } || m.howMet.lowercase().contains(q)
    }

    private fun encode(m: Meta): String = JSONObject()
        .put("tags", JSONArray(m.tags))
        .put("met", m.howMet)
        .put("private", m.private)
        .toString()

    private fun decode(s: String): Meta = runCatching {
        val o = JSONObject(s)
        val t = o.optJSONArray("tags")
        Meta(
            tags = (0 until (t?.length() ?: 0)).map { t!!.getString(it) },
            howMet = o.optString("met"),
            private = o.optBoolean("private"),
        )
    }.getOrDefault(Meta())
}
