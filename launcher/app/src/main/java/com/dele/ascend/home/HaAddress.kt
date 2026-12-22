package com.dele.ascend.home

import java.net.URI

/** Where Home Assistant lives. Your sign-in is only ever sent to an address that passes these rules. */
object HaAddress {
    sealed interface Result
    /** [base] is scheme, host and port, with no slash at the end. */
    data class Ok(val base: String) : Result
    data class Bad(val message: String) : Result

    private val HOME_NAMES = listOf(".local", ".lan", ".home", ".home.arpa", ".internal", ".localdomain")

    /** Tidies up what was typed. At home plain http is fine; anywhere else it must be https, or others could read your sign-in. */
    fun parse(typed: String): Result {
        val text = typed.trim()
        if (text.isEmpty()) return Bad("Type the address of your Home Assistant, for example homeassistant.local")
        val hasScheme = text.contains("://")
        val uri = runCatching { URI(if (hasScheme) text else "http://$text") }.getOrNull()
        val host = uri?.host?.lowercase()?.trimEnd('.')
        if (uri == null || host.isNullOrEmpty() || uri.userInfo != null) return Bad("That doesn't look like an address. Try homeassistant.local")
        val atHome = isHome(host)
        val scheme = if (hasScheme) uri.scheme.lowercase() else if (atHome) "http" else "https"
        if (scheme != "http" && scheme != "https") return Bad("The address should start with http:// or https://")
        if (scheme == "http" && !atHome) return Bad("Use an https:// address away from home. Over http, others could read your sign-in.")
        if (uri.port == 0 || uri.port > 65535) return Bad("That port number isn't right. Home Assistant normally uses 8123.")
        val port = if (uri.port > 0) uri.port else if (!hasScheme && atHome) 8123 else -1
        val usual = if (scheme == "http") 80 else 443
        return Ok("$scheme://$host" + if (port > 0 && port != usual) ":$port" else "")
    }

    /** True for addresses that only exist on a home network. */
    fun isHome(host: String): Boolean {
        val h = host.lowercase().removeSurrounding("[", "]").substringBefore('%')
        if (':' in h) return h == "::1" || Regex("^fe[89ab][0-9a-f]:.*").matches(h) || Regex("^f[cd][0-9a-f]{2}:.*").matches(h)
        val parts = h.split('.')
        if (parts.size == 4 && parts.all { p -> p.isNotEmpty() && p.all { it.isDigit() } }) {
            val n = parts.map { it.toIntOrNull() ?: 256 }
            if (n.any { it > 255 }) return false
            return n[0] == 10 || n[0] == 127 || (n[0] == 192 && n[1] == 168) || (n[0] == 172 && n[1] in 16..31) || (n[0] == 169 && n[1] == 254)
        }
        // A bare number such as 134744072 is another way to write a public address.
        if (parts.last().firstOrNull()?.isDigit() == true) return false
        return '.' !in h || HOME_NAMES.any { h.endsWith(it) }
    }
}
