package dev.shiraken.aura.data

import androidx.compose.runtime.Immutable

/** Buttons that can be placed on the in-call screen. The red end-call button always stays below them. */
enum class CallButton(val label: String) {
    MUTE("Mute"),
    KEYPAD("Keypad"),
    SPEAKER("Speaker"),
    HOLD("Hold"),
    ADD_CALL("Add call"),
    RECORD("Record"),
    BLOCK("Block"),
    WHATSAPP("WhatsApp"),
    VIDEO("Video"),
}

/**
 * Where each button sits on the in-call screen: a grid of [cols] × [ROWS] snap spots, read left to
 * right, top to bottom. A null spot is empty; a button in no spot is hidden.
 */
@Immutable
data class CallButtonLayout(val cols: Int, val slots: List<CallButton?>) {
    val rows: Int get() = ROWS
    /** Buttons not on the screen, offered when an empty spot is tapped. */
    val hidden: List<CallButton> get() = CallButton.entries.filter { it !in slots }

    fun at(row: Int, col: Int): CallButton? = slots.getOrNull(row * cols + col)

    /** Rows that have at least one button (empty rows take no space on the call screen). */
    fun usedRows(): List<Int> = (0 until ROWS).filter { r -> (0 until cols).any { at(r, it) != null } }

    /** Puts [button] in [slot]; whatever was there moves to where [button] came from (or is taken off). */
    fun place(button: CallButton, slot: Int): CallButtonLayout {
        if (slot !in slots.indices) return this
        val list = slots.toMutableList()
        val from = list.indexOf(button)
        val displaced = list[slot]
        if (from >= 0) list[from] = displaced
        list[slot] = button
        return copy(slots = list)
    }

    fun hide(button: CallButton): CallButtonLayout = copy(slots = slots.map { if (it == button) null else it })

    /** Same buttons in a grid [newCols] wide, keeping each one's row and column where possible. */
    fun withCols(newCols: Int): CallButtonLayout {
        if (newCols == cols) return this
        val list = MutableList<CallButton?>(newCols * ROWS) { null }
        val overflow = ArrayList<CallButton>()
        for (r in 0 until ROWS) for (c in 0 until cols) {
            val b = at(r, c) ?: continue
            if (c < newCols) list[r * newCols + c] = b else overflow += b
        }
        // Buttons that no longer fit go to the first free spots.
        overflow.forEach { b -> list.indexOfFirst { it == null }.takeIf { it >= 0 }?.let { list[it] = b } }
        return CallButtonLayout(newCols, list)
    }

    fun encode(): String = "$cols|" + slots.joinToString(",") { it?.name ?: "" }

    companion object {
        const val ROWS = 4
        val DEFAULT = CallButtonLayout(
            3,
            listOf(
                CallButton.MUTE, CallButton.KEYPAD, CallButton.SPEAKER,
                CallButton.HOLD, CallButton.ADD_CALL, CallButton.RECORD,
                null, null, null,
                null, null, null,
            ),
        )

        fun decode(s: String?): CallButtonLayout {
            if (s.isNullOrBlank()) return DEFAULT
            return runCatching {
                val cols = s.substringBefore('|').toInt().coerceIn(3, 4)
                val names = s.substringAfter('|').split(',')
                val seen = HashSet<CallButton>()
                val slots = List(cols * ROWS) { i ->
                    names.getOrNull(i)?.takeIf { it.isNotBlank() }
                        ?.let { n -> runCatching { CallButton.valueOf(n) }.getOrNull() }
                        ?.takeIf { seen.add(it) }
                }
                CallButtonLayout(cols, slots)
            }.getOrDefault(DEFAULT)
        }
    }
}
