package com.watch.shorts

import android.webkit.CookieManager
import android.webkit.WebStorage
import java.security.MessageDigest

/**
 * Вход через обычный аккаунт Google: сессия хранится в cookies WebView.
 * Эти же cookies используются и для запросов ленты, и во встроенном плеере.
 */
object GoogleAccount {
    private const val ORIGIN = "https://www.youtube.com"

    private fun cookieHeader(): String? =
        runCatching { CookieManager.getInstance().getCookie(ORIGIN) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }

    private fun cookieValue(header: String, name: String): String? =
        header.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("$name=") }
            ?.substringAfter("=")
            ?.takeIf { it.isNotEmpty() }

    fun isSignedIn(): Boolean {
        val c = cookieHeader() ?: return false
        return cookieValue(c, "SAPISID") != null || cookieValue(c, "__Secure-3PAPISID") != null
    }

    private fun sha1Hex(s: String): String =
        MessageDigest.getInstance("SHA-1")
            .digest(s.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /** Заголовки авторизованного веб-клиента YouTube (cookies + SAPISIDHASH). */
    fun authHeaders(): Map<String, String>? {
        val cookie = cookieHeader() ?: return null
        val sapisid = cookieValue(cookie, "SAPISID") ?: cookieValue(cookie, "__Secure-3PAPISID") ?: return null
        val ts = System.currentTimeMillis() / 1000
        val parts = mutableListOf<String>()
        fun add(label: String, value: String?) {
            if (value != null) parts.add("$label ${ts}_${sha1Hex("$ts $value $ORIGIN")}")
        }
        add("SAPISIDHASH", sapisid)
        add("SAPISID1PHASH", cookieValue(cookie, "__Secure-1PAPISID"))
        add("SAPISID3PHASH", cookieValue(cookie, "__Secure-3PAPISID"))
        return mapOf(
            "Cookie" to cookie,
            "Authorization" to parts.joinToString(" "),
            "X-Origin" to ORIGIN,
            "Origin" to ORIGIN,
            "X-Goog-AuthUser" to "0",
            "X-Youtube-Bootstrap-Logged-In" to "true"
        )
    }

    fun signOut() {
        runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
            WebStorage.getInstance().deleteAllData()
        }
    }
}
