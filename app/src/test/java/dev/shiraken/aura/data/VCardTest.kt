package dev.shiraken.aura.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VCardTest {
    @Test
    fun roundTripKeepsEverything() {
        val photo = ByteArray(4000) { (it % 251).toByte() }
        val card = BackupCard(
            name = "Zoë O'Brien; the \"2nd\"", given = "Zoë", family = "O'Brien",
            phones = listOf("+91 98765 43210" to "CELL", "*123#" to "OTHER"),
            emails = listOf("z@example.com" to "WORK"),
            company = "A, B & C; Ltd", title = "Lead", address = "1 Main St, Town", website = "https://example.com/a?b=1",
            birthday = "1994-04-12", nickname = "Zo", note = "line one\nline two \\ backslash " + "x".repeat(200) + " 😀".repeat(40),
            photo = photo, starred = true,
            socials = listOf("INSTAGRAM" to "zoe", "DISCORD" to "zoe#1"),
            fields = listOf("Gate; code" to "44,71"),
        )
        val out = VCard.parse(VCard.write(card) + VCard.write(BackupCard(name = "Second", phones = listOf("1" to "HOME"))))
        assertEquals(2, out.size)
        val r = out[0]
        assertEquals(card.name, r.name)
        assertEquals(card.given, r.given)
        assertEquals(card.family, r.family)
        assertEquals(card.phones, r.phones)
        assertEquals(card.emails, r.emails)
        assertEquals(card.company, r.company)
        assertEquals(card.title, r.title)
        assertEquals(card.address, r.address)
        assertEquals(card.website, r.website)
        assertEquals(card.birthday, r.birthday)
        assertEquals(card.nickname, r.nickname)
        assertEquals(card.note, r.note)
        assertArrayEquals(photo, r.photo)
        assertTrue(r.starred)
        assertEquals(card.socials, r.socials)
        assertEquals(card.fields, r.fields)
        assertEquals("Second", out[1].name)
    }

    @Test
    fun readsOtherPhonesVersion21() {
        val text = "BEGIN:VCARD\r\nVERSION:2.1\r\n" +
            "N;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:;Ren=C3=\r\n=A9e;;;\r\n" +
            "TEL;CELL;PREF:+1 202-555-0101\r\nitem1.EMAIL;HOME:r@example.com\r\nEND:VCARD\r\n"
        val r = VCard.parse(text).single()
        assertEquals("Renée", r.name)
        assertEquals(listOf("+1 202-555-0101" to "CELL"), r.phones)
        assertEquals(listOf("r@example.com" to "HOME"), r.emails)
    }
}
