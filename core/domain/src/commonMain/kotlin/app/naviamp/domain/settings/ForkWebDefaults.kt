package app.naviamp.domain.settings

/** Direcciones que Nazmo Web ya conoce (vienen del compose). Vacías en Android y Windows. */
object ForkWebDefaults {
    var serverUrl: String = ""
    var aurralUrl: String = ""
    var reviewUrl: String = ""
    /** El revisor ha contestado: la dirección se puede apuntar para los otros aparatos. */
    var reviewWorks: Boolean = false
    /** En la web, esta cuenta ya ha entrado en Aurral: su dirección se puede apuntar igual. */
    var aurralWorks: Boolean = false
    val fixedServer: Boolean get() = serverUrl.isNotEmpty()
}
