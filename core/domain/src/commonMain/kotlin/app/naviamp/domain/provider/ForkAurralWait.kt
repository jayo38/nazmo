package app.naviamp.domain.provider

/** Aurral ha cerrado la entrada un rato por demasiados intentos fallidos. No es que esté apagado ni que la clave esté mal. */
class ForkAurralWait(val seconds: Long) : Exception(
    "Aurral ha recibido demasiados intentos de entrada fallidos y pide esperar " +
        ((seconds + 59) / 60).coerceAtLeast(1).let { if (it == 1L) "1 minuto" else "$it minutos" } +
        ". Después, revisa el usuario y la contraseña de Aurral.",
)
