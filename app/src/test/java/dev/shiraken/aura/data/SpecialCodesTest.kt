package dev.shiraken.aura.data

import dev.shiraken.aura.ui.dialer.SpecialCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpecialCodesTest {
    @Test
    fun kinds() {
        assertEquals(SpecialCodes.Kind.SYSTEM, SpecialCodes.kindOf("*#*#4636#*#*"))
        assertEquals(SpecialCodes.Kind.IMEI, SpecialCodes.kindOf("*#06#"))
        assertEquals(SpecialCodes.Kind.SAR, SpecialCodes.kindOf("*#07#"))
        // Carrier codes and numbers are dialled normally.
        assertNull(SpecialCodes.kindOf("*123#"))
        assertNull(SpecialCodes.kindOf("*#21#"))
        assertNull(SpecialCodes.kindOf("*#*#4636#*#"))
        assertNull(SpecialCodes.kindOf("9876543210"))
    }
}
