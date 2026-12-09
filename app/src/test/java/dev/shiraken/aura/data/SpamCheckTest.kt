package dev.shiraken.aura.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpamCheckTest {
    private fun texts(w: List<CallWarning>) = w.map { it.text }

    @Test
    fun indianSeries() {
        assertEquals(WarnLevel.CAUTION, SpamCheck.worst(SpamCheck.check("+91 1401234567", "IN", false, false)))
        assertEquals(WarnLevel.CAUTION, SpamCheck.worst(SpamCheck.check("01409876543", "in", false, false)))
        assertEquals(WarnLevel.SAFE, SpamCheck.worst(SpamCheck.check("1600123456", "IN", false, false)))
        assertTrue(SpamCheck.check("+91 98765 43210", "IN", false, false).isEmpty())
    }

    @Test
    fun international() {
        assertEquals(listOf("International call from Pakistan"), texts(SpamCheck.check("+92 300 1234567", "IN", false, false)))
        assertEquals(listOf("International call from Vietnam"), texts(SpamCheck.check("0084 912345678", "IN", false, false)))
        assertTrue(SpamCheck.check("+1 202 555 0101", "US", false, false).isEmpty())
        // Saved contacts abroad are not flagged.
        assertTrue(SpamCheck.check("+44 20 7946 0000", "IN", true, false).isEmpty())
    }

    @Test
    fun reportedSpoofedHiddenRepeated() {
        assertEquals(WarnLevel.DANGER, SpamCheck.worst(SpamCheck.check("9876543210", "IN", false, reportedSpam = true)))
        assertEquals(WarnLevel.DANGER, SpamCheck.worst(SpamCheck.check("9876543210", "IN", false, false, spoofed = true)))
        assertEquals(listOf("Hidden number"), texts(SpamCheck.check("", "IN", false, false)))
        assertEquals(listOf("Called you 4 times today"), texts(SpamCheck.check("9876543210", "IN", false, false, callsToday = 4)))
    }
}
