package dev.shiraken.aura.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SocialHandleTest {
    @Test
    fun cleansPastedLinksAndAts() {
        assertEquals("riya.k", SocialNetwork.cleanHandle("@riya.k"))
        assertEquals("riya.k", SocialNetwork.cleanHandle("https://www.instagram.com/riya.k/?igsh=abc"))
        assertEquals("riya.k", SocialNetwork.cleanHandle("instagram.com/_u/riya.k"))
        assertEquals("100012345678", SocialNetwork.cleanHandle("https://www.facebook.com/profile.php?id=100012345678"))
        assertEquals("riyak", SocialNetwork.cleanHandle("https://www.youtube.com/@riyak"))
        assertEquals("riya", SocialNetwork.cleanHandle("t.me/riya"))
    }
}
