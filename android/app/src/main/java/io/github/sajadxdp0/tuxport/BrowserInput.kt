package io.github.sajadxdp0.tuxport

import android.net.Uri
import java.net.URI
import java.net.URISyntaxException

/** Turns omnibox text into a web URL without treating arbitrary input as a navigable scheme. */
internal object BrowserInput {
    private const val SEARCH = "https://duckduckgo.com/?q="

    fun resolve(input: String): String? {
        val text = input.trim()
        if (text.isEmpty() || text.any { it.isISOControl() }) return null
        if (text.startsWith("http://", ignoreCase = true) || text.startsWith("https://", ignoreCase = true)) {
            return text.takeIf(BrowserBridge::isWebUrl)
        }
        if (text.contains(' ') || text.startsWith("javascript:", ignoreCase = true) ||
            text.startsWith("data:", ignoreCase = true) || text.startsWith("file:", ignoreCase = true)
        ) {
            return SEARCH + Uri.encode(text)
        }
        val looksLikeHost = text.contains('.') || text.contains(':') || text.startsWith("localhost", ignoreCase = true)
        val candidate = "https://$text"
        return if (looksLikeHost && BrowserBridge.isWebUrl(candidate)) candidate else SEARCH + Uri.encode(text)
    }

    fun host(url: String): String = try {
        URI(url).host ?: url
    } catch (_: URISyntaxException) {
        url
    } catch (_: IllegalArgumentException) {
        url
    }
}
