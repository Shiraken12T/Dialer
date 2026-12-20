package dev.shiraken.aura.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallButtonsTest {
    private val d = CallButtonLayout.DEFAULT

    @Test
    fun roundTrip() {
        assertEquals(d, CallButtonLayout.decode(d.encode()))
        assertEquals(d, CallButtonLayout.decode(null))
        assertEquals(d, CallButtonLayout.decode("garbage"))
    }

    @Test
    fun placeSwapsAndHides() {
        // Mute onto Record's spot: they swap.
        val s = d.place(CallButton.MUTE, 5)
        assertEquals(CallButton.MUTE, s.slots[5])
        assertEquals(CallButton.RECORD, s.slots[0])
        // Into an empty spot: the old spot empties.
        val e = d.place(CallButton.HOLD, 7)
        assertNull(e.slots[3])
        assertEquals(CallButton.HOLD, e.slots[7])
        // Hide, then place from hidden.
        val h = d.hide(CallButton.RECORD)
        assertTrue(CallButton.RECORD in h.hidden)
        assertEquals(CallButton.RECORD, h.place(CallButton.RECORD, 8).slots[8])
        assertEquals(listOf(0, 1), d.usedRows())
    }

    @Test
    fun oldThreeRowLayoutsStillLoad() {
        val old = CallButtonLayout.decode("3|MUTE,KEYPAD,SPEAKER,HOLD,ADD_CALL,RECORD,,,")
        assertEquals(d, old)
        assertTrue(CallButton.WHATSAPP in old.hidden)
    }

    @Test
    fun columns() {
        val four = d.withCols(4)
        assertEquals(16, four.slots.size)
        assertEquals(CallButton.SPEAKER, four.at(0, 2))
        val back = four.place(CallButton.MUTE, 3).withCols(3)
        // Mute was in column 4: it moves to the first free spot instead of disappearing.
        assertTrue(CallButton.MUTE in back.slots)
        assertEquals(12, back.slots.size)
    }
}
