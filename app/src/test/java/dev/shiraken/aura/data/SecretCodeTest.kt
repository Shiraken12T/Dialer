package dev.shiraken.aura.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretCodeTest {
    @Test
    fun codes() {
        assertTrue(isValidSecretCode("2580"))
        assertTrue(isValidSecretCode(DEFAULT_PRIVATE_CODE))
        assertFalse(isValidSecretCode("123"))
        assertFalse(isValidSecretCode("*#*#"))
        assertFalse(isValidSecretCode("12a4"))
        assertTrue(opensWhenTyped("*#7748#"))
        assertFalse(opensWhenTyped("2580"))
    }
}
