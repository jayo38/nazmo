package app.naviamp.domain.provider

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Fork (Nazmo 77): lo recién solicitado se descarga antes. Aurral no deja adelantar una descarga, pero
 * «Reintentar» manda al final las que están en espera: se usa con las peticiones propias anteriores.
 */
object ForkRequestPriority {
    /** Apagado en las pruebas del código heredado. Lo enciende el almacén de ajustes. */
    var enabled = false

    /** Una descarga de Aurral. [requestedBy] es el usuario que la pidió. */
    data class Row(val jobId: String, val status: String?, val fromLibrary: Boolean, val requestedBy: String?,
        val requestedAtMillis: Long, val canControl: Boolean, val group: String?)

    /** Lo pedido en la misma tanda no se adelanta entre sí. */
    const val BatchMillis = 10L * 60 * 1000
    const val MaxMoved = 60

    /**
     * Qué pasa detrás, de más antigua a más nueva. Solo peticiones propias que siguen en cola: ni las de
     * otras personas, ni las de las listas, ni un disco que ya se está bajando.
     */
    fun toMoveBack(rows: List<Row>, username: String, justRequested: Set<String>, now: Long): List<String> {
        val busyGroups = rows.filter { it.status == "processing" }.mapNotNull { it.group }.toSet()
        return rows.filter {
            it.status == "pending" && it.fromLibrary && it.canControl && it.jobId !in justRequested &&
                it.requestedBy.equals(username, ignoreCase = true) && now - it.requestedAtMillis > BatchMillis &&
                (it.group == null || it.group !in busyGroups)
        }.sortedBy { it.requestedAtMillis }.map { it.jobId }.distinct().take(MaxMoved)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var waiting: Job? = null
    private var recent: Set<String> = emptySet()

    /** Espera un poco por si se piden varias seguidas y luego lo hace una vez, sin frenar la petición. */
    fun requested(jobIds: List<String>, move: suspend (justRequested: Set<String>) -> Unit) {
        if (!enabled) return
        recent = (recent + jobIds).toList().takeLast(300).toSet()
        waiting?.cancel()
        waiting = scope.launch {
            delay(4_000)
            val ids = recent
            // Aparte: una petición nueva no debe cortar a medias el cambio de sitio.
            scope.launch { runCatching { move(ids) } }
        }
    }
}
