package dev.shiraken.aura.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BirthdaysTest {
    @Test
    fun parsesStoredFormats() {
        assertEquals(Triple(4, 12, 1994), Birthdays.parse("1994-04-12"))
        assertEquals(Triple(4, 12, null), Birthdays.parse("--04-12"))
        assertEquals(Triple(4, 12, 1994), Birthdays.parse("19940412"))
        assertEquals(Triple(4, 12, null), Birthdays.parse("1604-04-12")) // Google's "no year"
        assertNull(Birthdays.parse("next week"))
    }
}
