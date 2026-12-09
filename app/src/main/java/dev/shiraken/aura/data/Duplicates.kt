package dev.shiraken.aura.data

import dev.shiraken.aura.core.util.PhoneFormat

/** A set of contacts that look like the same person, and why. */
data class DuplicateGroup(val contacts: List<Contact>, val reason: String) {
    val key: String get() = contacts.joinToString("-") { it.id.toString() }
}

/**
 * Finds contacts that are probably the same person: they share a phone number (compared on the
 * trailing digits, so "+1 202…" and "202…" match) or have the same name ignoring case and spacing.
 */
object Duplicates {
    private val separators = Regex("[^\\p{L}\\p{N}]+")

    fun find(contacts: List<Contact>): List<DuplicateGroup> {
        if (contacts.size < 2) return emptyList()
        val parent = IntArray(contacts.size) { it }
        fun root(i: Int): Int { var x = i; while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x] }; return x }
        fun join(a: Int, b: Int) { val ra = root(a); val rb = root(b); if (ra != rb) parent[rb] = ra }

        val byNumber = HashMap<String, Int>()
        val byName = HashMap<String, Int>()
        val sharedNumber = HashSet<Int>()
        contacts.forEachIndexed { i, c ->
            c.phones.forEach { p ->
                val digits = PhoneFormat.normalize(p.number).trimStart('+')
                if (digits.length >= 6) {
                    val k = digits.takeLast(9)
                    byNumber[k]?.let { j -> join(j, i); sharedNumber += i; sharedNumber += j } ?: run { byNumber[k] = i }
                }
            }
            val name = c.name.lowercase().replace(separators, " ").trim()
            if (name.isNotEmpty() && name.any { it.isLetter() }) {
                byName[name]?.let { j -> join(j, i) } ?: run { byName[name] = i }
            }
        }
        return contacts.indices.groupBy { root(it) }.values
            .filter { it.size > 1 }
            .map { idx ->
                DuplicateGroup(
                    idx.map { contacts[it] }.sortedByDescending { it.phones.size + (if (it.photoUri != null) 1 else 0) },
                    if (idx.any { it in sharedNumber }) "Same phone number" else "Same name",
                )
            }
            .sortedBy { it.contacts.first().sortKey }
    }
}
