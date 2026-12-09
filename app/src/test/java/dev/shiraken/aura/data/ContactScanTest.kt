package dev.shiraken.aura.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactScanTest {
    @Test
    fun businessCard() {
        val s = ContactScan.fromCardText(
            """
            RAHUL SHARMA
            Senior Product Manager
            Brightwave Technologies Pvt Ltd
            Mob: +91 98765 43210
            Off: 022-4567 8901
            rahul.sharma@brightwave.in
            www.brightwave.in
            4th Floor, Orbit Tower, Andheri East, Mumbai 400069
            """.trimIndent(),
        )
        assertEquals("Rahul Sharma", s.name)
        assertEquals("Senior Product Manager", s.title)
        assertEquals("Brightwave Technologies Pvt Ltd", s.company)
        assertEquals(listOf("rahul.sharma@brightwave.in"), s.emails)
        assertEquals(2, s.phones.size)
        assertTrue(s.phones[0].endsWith("98765 43210"))
        assertEquals("www.brightwave.in", s.website)
        assertTrue(s.address.contains("Orbit Tower"))
    }

    @Test
    fun qrFormats() {
        val v = ContactScan.fromQr("BEGIN:VCARD\r\nVERSION:3.0\r\nFN:Asha Rao\r\nTEL;TYPE=CELL:+919812345678\r\nEMAIL:asha@x.com\r\nEND:VCARD")!!
        assertEquals("Asha Rao", v.name)
        assertEquals(listOf("+919812345678"), v.phones)
        assertEquals(listOf("asha@x.com"), v.emails)

        val m = ContactScan.fromQr("MECARD:N:Rao,Asha;TEL:+919812345678;EMAIL:asha@x.com;;")!!
        assertEquals("Asha Rao", m.name)
        assertEquals(listOf("+919812345678"), m.phones)

        assertEquals(listOf("+91 98123 45678"), ContactScan.fromQr("tel:+91 98123 45678")!!.phones)
        assertEquals(listOf("9812345678"), ContactScan.fromQr("9812345678")!!.phones)
        assertNull(ContactScan.fromQr("https://example.com"))
    }
}
