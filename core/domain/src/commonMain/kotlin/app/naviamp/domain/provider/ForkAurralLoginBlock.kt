package app.naviamp.domain.provider

/**
 * Aurral ha frenado los inicios de sesión (429). [exactWait] es true cuando el servidor dijo cuánto esperar
 * (Retry-After); sin eso es el freno del proxy y se espera un minuto.
 */
class ForkAurralLoginBlocked(val retryAtEpochMillis: Long, val exactWait: Boolean) :
    Exception("Aurral login is blocked")

/** El aviso de bloqueo viaja como clave de estado, para que la pantalla pueda hacer la cuenta atrás. */
data class ForkAurralLoginBlock(val retryAtEpochMillis: Long, val exactWait: Boolean) {
    val statusKey: String get() = "$Prefix$retryAtEpochMillis:${if (exactWait) 1 else 0}"

    /** «Conectar» solo se desactiva mientras dura una espera que el servidor ha fijado. */
    fun disablesConnect(nowEpochMillis: Long): Boolean = exactWait && nowEpochMillis < retryAtEpochMillis

    fun message(nowEpochMillis: Long): String {
        val seconds = (retryAtEpochMillis - nowEpochMillis + 999L) / 1_000L
        return when {
            seconds <= 0L -> "Ya puedes volver a probar"
            !exactWait -> "Demasiados intentos seguidos. Espera un minuto"
            seconds < 60L -> "Demasiados intentos. Podrás volver a probar en $seconds s"
            else -> "Demasiados intentos. Podrás volver a probar en ${(seconds + 59L) / 60L} min"
        }
    }

    companion object {
        private const val Prefix = "connection_aurral_locked:"

        fun parse(statusKey: String?): ForkAurralLoginBlock? {
            val parts = statusKey?.takeIf { it.startsWith(Prefix) }?.removePrefix(Prefix)?.split(':') ?: return null
            if (parts.size != 2) return null
            return ForkAurralLoginBlock(parts[0].toLongOrNull() ?: return null, parts[1] == "1")
        }
    }
}
