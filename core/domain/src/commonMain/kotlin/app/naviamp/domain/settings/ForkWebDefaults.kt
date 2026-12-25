package app.naviamp.domain.settings

/** Direcciones que Nazmo Web ya conoce (vienen del compose). Vacías en Android y Windows. */
object ForkWebDefaults {
    var serverUrl: String = ""
    var aurralUrl: String = ""
    var reviewUrl: String = ""
    /** El revisor ha contestado: la dirección se puede apuntar para los otros aparatos. */
    var reviewWorks: Boolean = false
    val fixedServer: Boolean get() = serverUrl.isNotEmpty()
}
