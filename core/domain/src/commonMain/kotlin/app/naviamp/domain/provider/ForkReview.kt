package app.naviamp.domain.provider

/** «Para revisar»: canciones cuyo sonido no es el de su título. Las detecta una API aparte del servidor. */
data class ForkReviewSong(
    val id: String,
    /** Para escucharla; sin él no se puede. */
    val navidromeId: String?,
    val title: String,
    val artistName: String,
    val soundsLike: String?,
    val damaged: Boolean,
    val searching: Boolean,
    val notFound: Boolean,
)

data class ForkReviewList(val pending: Int, val songs: List<ForkReviewSong>)

/** «Modo automático»: el servidor cambia solo las canciones claramente malas. */
data class ForkReviewAuto(val active: Boolean, val changedToday: Int, val dailyMax: Int)

/** Si el usuario es el administrador de Navidrome: lo demás no ve nada que cambie el servidor. */
object ForkAdmin {
    val isAdmin = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** Lo que puede hacer la conexión de ahora mismo; lo pone NaviampCore. */
    var service: () -> ForkAdminService? = { null }
}

/** [status] es el código HTTP (0 si no hubo respuesta); el mensaje ya viene listo para enseñar. */
class ForkReviewException(val status: Int, message: String) : RuntimeException(message)

/** Usa la sesión de Navidrome ya iniciada; la dirección la pone el usuario en Ajustes. */
interface ForkReviewService {
    suspend fun list(baseUrl: String): ForkReviewList
    suspend fun keep(baseUrl: String, id: String)
    suspend fun searchAgain(baseUrl: String, id: String)
    suspend fun automatic(baseUrl: String): ForkReviewAuto
    suspend fun setAutomatic(baseUrl: String, active: Boolean): ForkReviewAuto

    companion object {
        /** Clave en ForkPrefs de «Dirección del revisor». */
        const val UrlKey = "review_url"
        /** Marca de las muestras que en realidad son una canción de Navidrome. */
        const val PreviewPrefix = "revisar:"
    }
}
