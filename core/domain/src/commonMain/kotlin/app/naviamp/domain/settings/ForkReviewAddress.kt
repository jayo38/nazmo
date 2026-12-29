package app.naviamp.domain.settings

/**
 * La dirección del revisor que Nazmo Web apunta en «Nazmo · datos» (`u:revisar=<url codificada>`).
 * Se le envía la sesión de Navidrome, así que solo vale https o una dirección de la red de casa.
 */
object ForkReviewAddress {
    private const val Line = "u:revisar="
    /** v74: la de Aurral, para que la app no la pida. */
    const val AurralLine = "u:aurral="

    fun fromCloud(comment: String?, line: String = Line): String? {
        if (comment == null || !comment.startsWith("nazmo1|")) return null
        val value = comment.split('|').lastOrNull { it.startsWith(line) }?.removePrefix(line) ?: return null
        return decode(value).trim().takeIf(::isSafe)
    }

    /** Nazmo Web apunta aquí el revisor. La de https sirve también fuera de casa: no se cambia por una de http. */
    fun withAddress(parts: List<String>, address: String, line: String = Line): List<String> {
        val next = encode(address)
        val saved = parts.firstOrNull { it.startsWith(line) }?.removePrefix(line).orEmpty()
        if (saved == next || (saved.startsWith("https") && !next.startsWith("https"))) return parts
        return parts.filterNot { it.startsWith(line) } + (line + next)
    }

    private fun encode(value: String): String = buildString {
        value.encodeToByteArray().forEach { byte ->
            val code = byte.toInt() and 0xff
            val char = code.toChar()
            if (code < 128 && (char.isLetterOrDigit() || char in "-_.~")) append(char)
            else append('%').append(code.toString(16).uppercase().padStart(2, '0'))
        }
    }

    fun isSafe(address: String): Boolean {
        val text = address.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() || it == '\\' }) return false
        val scheme = if ("://" in text) text.substringBefore("://").lowercase() else "http"
        val authority = text.substringAfter("://").takeWhile { it != '/' && it != '?' && it != '#' }
        if (authority.isEmpty() || '@' in authority) return false
        return when (scheme) {
            "https" -> true
            "http" -> isHome(authority)
            else -> false
        }
    }

    private fun isHome(authority: String): Boolean {
        if (authority.startsWith("[")) return authority.substringBefore(']') == "[::1"
        val host = authority.substringBefore(':').lowercase()
        val parts = host.split('.')
        val numbers = parts.map { it.toIntOrNull() }
        if (parts.size == 4 && numbers.all { it != null && it in 0..255 }) {
            val (a, b) = numbers.map { it!! }
            return a == 10 || a == 127 || (a == 192 && b == 168) || (a == 172 && b in 16..31)
        }
        // Nombres que solo existen en casa: «casaos», «casaos.local», «nas.lan».
        if (parts.size == 1) return host.isNotEmpty() && host.any { it.isLetter() } && !host.startsWith("0x")
        return parts.last() == "local" || parts.last() == "lan" || host.endsWith(".home.arpa")
    }

    private fun decode(value: String): String {
        val bytes = mutableListOf<Byte>()
        var i = 0
        while (i < value.length) {
            val hex = if (value[i] == '%' && i + 2 < value.length) value.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (hex != null) {
                bytes += hex.toByte()
                i += 3
            } else {
                value[i].toString().encodeToByteArray().forEach { bytes += it }
                i++
            }
        }
        return bytes.toByteArray().decodeToString()
    }
}
