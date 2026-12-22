package app.naviamp.presentation

/**
 * Fork (Nazmo): comprobación ligera de que el servidor sigue respondiendo con la sesión ya abierta.
 * Si deja de responder (o se va la red), la app pasa sola a "sin conexión" con lo descargado y
 * vuelve a conectarse sola cuando el servidor regresa.
 */
internal object ForkServerProbe {
    /** Devuelve false solo si el servidor no se alcanza (red, DNS, tiempo agotado, 5xx). */
    var probe: (suspend () -> Boolean)? = null

    const val IntervalMillis = 15_000L
    const val TimeoutMillis = 12_000L

    /** Fallos seguidos antes de pasar a sin conexión (evita saltos por red lenta o cortes breves). */
    const val MissesBeforeOffline = 3

    /** Espera tras aviso de pérdida de red (cambio 5G↔4G o wifi↔datos) antes de darla por perdida. */
    const val NetworkLossGraceMillis = 4_000L
}
