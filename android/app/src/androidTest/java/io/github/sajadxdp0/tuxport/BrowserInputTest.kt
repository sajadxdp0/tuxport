package io.github.sajadxdp0.tuxport

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Omnibox parsing must distinguish addresses from searches without opening arbitrary schemes. */
@RunWith(AndroidJUnit4::class)
class BrowserInputTest {
    @Test fun explicitWebAddressesStayIntact() {
        val url = "https://example.com/auth?state=a%2Bb&code=test"
        assertEquals(url, BrowserInput.resolve(url))
        assertEquals("http://example.com/path", BrowserInput.resolve("http://example.com/path"))
    }

    @Test fun hostLikeInputGetsHttps() {
        assertEquals("https://example.com/path", BrowserInput.resolve("example.com/path"))
        assertEquals("https://localhost:8080/status", BrowserInput.resolve("localhost:8080/status"))
    }

    @Test fun wordsBecomeSearches() {
        val result = BrowserInput.resolve("arm64 linux terminal")!!
        assertTrue(result.startsWith("https://duckduckgo.com/?q="))
        assertTrue(result.contains("arm64"))
        assertTrue(BrowserInput.resolve("hello")!!.contains("hello"))

    }
    @Test fun malformedExplicitAddressIsRejected() {
        assertNull(BrowserInput.resolve("https://"))
        assertNull(BrowserInput.resolve(""))
        assertNull(BrowserInput.resolve("https://example.com/\npath"))
    }

    @Test fun hostDisplayOmitsSchemePathAndPort() {
        assertEquals("example.com", BrowserInput.host("https://example.com:8443/path?q=1"))
        assertEquals("localhost", BrowserInput.host("http://localhost:8080/"))
    }
}
