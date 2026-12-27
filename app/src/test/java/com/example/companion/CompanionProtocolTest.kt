package com.example.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionProtocolTest {

    @Test
    fun youtubeLinks() {
        assertEquals(YouTubeTarget.Video("dQw4w9WgXcQ"), CompanionProtocol.parseYouTube("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(YouTubeTarget.Video("dQw4w9WgXcQ", 90), CompanionProtocol.parseYouTube("https://youtu.be/dQw4w9WgXcQ?t=90"))
        assertEquals(YouTubeTarget.Video("dQw4w9WgXcQ", 83), CompanionProtocol.parseYouTube("youtu.be/dQw4w9WgXcQ?t=1m23s"))
        assertEquals(YouTubeTarget.Video("abcdefghijk"), CompanionProtocol.parseYouTube("https://m.youtube.com/shorts/abcdefghijk"))
        assertEquals(YouTubeTarget.Video("abcdefghijk"), CompanionProtocol.parseYouTube("https://music.youtube.com/watch?v=abcdefghijk&list=RD123"))
        assertEquals(YouTubeTarget.Playlist("PLabcdefghij"), CompanionProtocol.parseYouTube("https://www.youtube.com/playlist?list=PLabcdefghij"))
    }

    @Test
    fun otherLinksAreRefused() {
        assertNull(CompanionProtocol.parseYouTube("https://example.com/watch?v=dQw4w9WgXcQ"))
        assertNull(CompanionProtocol.parseYouTube("https://youtube.com.evil.example/watch?v=dQw4w9WgXcQ"))
        assertNull(CompanionProtocol.parseYouTube("javascript:alert(1)"))
        assertNull(CompanionProtocol.parseYouTube("https://www.youtube.com/watch?v=short"))
        assertNull(CompanionProtocol.parseYouTube("https://www.youtube.com/@channel"))
        assertNull(CompanionProtocol.parseYouTube(""))
        assertNull(CompanionProtocol.parseYouTube(null))
    }

    @Test
    fun youtubeAppUri() {
        assertEquals("vnd.youtube:dQw4w9WgXcQ?t=5", CompanionProtocol.youTubeAppUri(YouTubeTarget.Video("dQw4w9WgXcQ", 5)))
        assertEquals("vnd.youtube:dQw4w9WgXcQ", CompanionProtocol.youTubeAppUri(YouTubeTarget.Video("dQw4w9WgXcQ")))
    }

    @Test
    fun keysAndText() {
        assertEquals(RemoteKey.VOLUME_UP, CompanionProtocol.parseKey("volume_up"))
        assertNull(CompanionProtocol.parseKey("POWER_OFF"))
        assertEquals("дууг 30 болго", CompanionProtocol.cleanText("  дууг 30 болго\n"))
        assertNull(CompanionProtocol.cleanText("   "))
        assertEquals(CompanionProtocol.MAX_TEXT, CompanionProtocol.cleanText("а".repeat(2000))!!.length)
    }

    @Test
    fun seconds() {
        assertEquals(3723, CompanionProtocol.parseSeconds("1h2m3s"))
        assertEquals(45, CompanionProtocol.parseSeconds("45s"))
        assertNull(CompanionProtocol.parseSeconds("abc"))
    }

    @Test
    fun attemptLimiter() {
        var now = 0L
        val l = AttemptLimiter(maxAttempts = 2, windowMs = 1000) { now }
        assertTrue(l.tryAcquire())
        assertTrue(l.tryAcquire())
        assertFalse(l.tryAcquire())
        now = 1500
        assertTrue(l.tryAcquire())
    }

    @Test
    fun qrMatrixEncodesUrl() {
        val m = QrMatrix.encode("http://192.168.1.20:8765/#pair=0123456789abcdef0123456789abcdef")
        assertTrue(m.size >= 21)
        // Finder pattern: top-left corner module is dark.
        assertTrue(m.get(0, 0))
    }
}
