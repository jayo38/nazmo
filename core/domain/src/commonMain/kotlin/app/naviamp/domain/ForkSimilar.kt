package app.naviamp.domain

/** «Seguir con parecidas» del ⋮: la cola inteligente a mano, desde la canción elegida. */
object ForkSimilar {
    var play: (trackId: String) -> Unit = {}
    /** Lo que ha puesto la cola inteligente: arriba del reproductor sale «Similares». */
    val ids = kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet())
}
