package app.naviamp.domain.provider

/** Una cuenta de música, junte o no los dos sitios. */
data class ForkAccount(
    val name: String,
    val inNavidrome: Boolean,
    val inAurral: Boolean,
    val admin: Boolean,
    val listenBrainz: String? = null,
    /** Es la cuenta que está dentro y su contraseña de Navidrome no es la de Aurral. */
    val passwordsDiffer: Boolean = false,
)

/** [aurral] es false si no hay Aurral conectado; [aurralProblem], por qué no contesta. */
data class ForkAccountList(val accounts: List<ForkAccount>, val aurral: Boolean, val aurralProblem: String? = null)

/** Un paso del trabajo, para enseñar qué ha ido bien y qué no. */
data class ForkAdminStep(val name: String, val ok: Boolean, val detail: String? = null)

data class ForkWebState(val version: String, val latest: String?, val aurralUrl: String?,
    val working: Boolean = false, val error: String? = null) {
    val outdated: Boolean get() = latest != null && latest != version
}

/** El mensaje ya viene listo para enseñar. */
class ForkAdminException(message: String) : RuntimeException(message)

/** v75: lo que hace el administrador sin salir de Nazmo. */
interface ForkAdminService {
    suspend fun accounts(): ForkAccountList
    /** Crea la cuenta en Navidrome y en Aurral. Falla antes de tocar nada si los datos no valen o ya existe. */
    suspend fun create(name: String, password: String, listenBrainzToken: String): List<ForkAdminStep>
    /** Misma contraseña en los dos sitios; si falta en uno, la crea ahí. Nunca toca administradores. */
    suspend fun setPassword(name: String, password: String): List<ForkAdminStep>
    suspend fun delete(name: String): List<ForkAdminStep>
    /** De quién es el token de ListenBrainz; null si no vale. */
    suspend fun listenBrainzUser(token: String): String?
    /** Pone en Navidrome, para la cuenta que está dentro, la contraseña que ya vale en Aurral. */
    suspend fun matchOwnPassword(navidromePassword: String, aurralPassword: String)
    /** Página de Aurral que conoce la app; null si solo conoce su API. */
    val aurralPage: String?
    suspend fun webState(): ForkWebState
    suspend fun updateWeb()
    suspend fun restartWeb()
}

object ForkAccountRules {
    /** Aurral exige 8; Navidrome no pone mínimo, así que lo pone Nazmo. */
    const val MinPassword = 8
    private val Name = Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,39}")

    fun nameProblem(name: String): String? = when {
        name.isBlank() -> "Escribe un nombre"
        !Name.matches(name) -> "El nombre, solo con letras sin acentos, números, punto o guion"
        else -> null
    }

    fun passwordProblem(password: String): String? = when {
        password.length < MinPassword -> "La contraseña necesita $MinPassword letras o números, o más"
        password != password.trim() || password.any { it.isISOControl() } -> "La contraseña no puede empezar ni acabar con un espacio"
        else -> null
    }

    /** «https://web/revisar» y «https://web/aurral» son la misma Nazmo Web. */
    fun webAddress(vararg known: String?): String? = known.firstNotNullOfOrNull { value ->
        val clean = value?.trim()?.trimEnd('/').orEmpty()
        listOf("/revisar", "/aurral").firstOrNull(clean::endsWith)?.let { clean.removeSuffix(it) }?.takeIf { "://" in it }
    }
}
