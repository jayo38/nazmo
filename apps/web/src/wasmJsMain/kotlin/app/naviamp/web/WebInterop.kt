@file:OptIn(ExperimentalWasmJsInterop::class)

package app.naviamp.web

import kotlin.js.Promise

/** Puentes con `nazmo-web.js`. */
internal external object nazmoDb {
    fun run(sql: String, args: JsArray<JsAny?>): Int
    fun query(sql: String, args: JsArray<JsAny?>): JsAny
    fun next(cursor: JsAny): Boolean
    fun esNulo(cursor: JsAny, index: Int): Boolean
    fun texto(cursor: JsAny, index: Int): String
    fun numero(cursor: JsAny, index: Int): Double
    fun bytes(cursor: JsAny, index: Int): JsAny
    fun cerrar(cursor: JsAny)
    fun transaccion(activa: Boolean)
}

internal external object nazmoArchivos {
    fun existe(ruta: String): Boolean
    fun tamano(ruta: String): Double
    fun empezar(): JsAny
    fun anadir(partes: JsAny, bytes: JsAny)
    fun terminar(partes: JsAny, ruta: String): Promise<JsNumber>
    fun borrar(ruta: String): Boolean
    fun temporal(partes: JsAny): String
}

internal external interface NazmoSonido : JsAny {
    fun poner(url: String, desde: Double, aviso: (String, String) -> Unit)
    fun pausar()
    fun seguir()
    fun parar()
    fun saltar(segundos: Double)
    fun volumen(valor: Double)
    fun ecualizar(activo: Boolean, bandas: String)
    fun posicion(): Double
    fun duracion(): Double
}

internal external val nazmoAudio: NazmoSonido
internal external val nazmoMuestra: NazmoSonido

internal external object nazmoMedia {
    fun accion(nombre: String, aviso: ((Double) -> Unit)?)
    fun datos(titulo: String?, artista: String, album: String, caratula: String?)
    fun estado(estado: String, posicion: Double, duracion: Double)
    fun imagen(bytes: JsAny): String
    fun soltar(url: String)
}

internal external object nazmoPantalla { fun encender(si: Boolean) }

internal external fun nazmoTeclas(aviso: (String) -> Unit)

internal external object nazmoCopia {
    fun bajar(nombre: String, texto: String)
    fun elegir(): Promise<JsString?>
}

/** En iPhone y iPad el ecualizador del navegador corta la música al bloquear la pantalla. */
internal fun isApplePhone(): Boolean = js(
    "/iPhone|iPad|iPod/.test(navigator.userAgent) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1)",
)

internal external fun nazmoListo(): Promise<JsAny?>

private fun newBytes(size: Int): JsAny = js("new Uint8Array(size)")
private fun setByte(target: JsAny, index: Int, value: Int): Unit = js("{ target[index] = value; }")
private fun getByte(source: JsAny, index: Int): Int = js("source[index]")
private fun byteCount(source: JsAny): Int = js("source.length")

internal fun ByteArray.toJsBytes(count: Int = size): JsAny =
    newBytes(count).also { target -> for (i in 0 until count) setByte(target, i, this[i].toInt()) }

internal fun JsAny.toByteArray(): ByteArray = ByteArray(byteCount(this)) { getByte(this, it).toByte() }

internal fun storageRead(key: String): String? = js("localStorage.getItem(key)")
internal fun storageWrite(key: String, value: String): Unit = js("{ localStorage.setItem(key, value); }")
internal fun storageRemove(key: String): Unit = js("{ localStorage.removeItem(key); }")
internal fun openLink(uri: String): Unit = js("{ window.open(uri, '_blank', 'noopener'); }")
internal fun hideLoading(): Unit = js("{ document.getElementById('carga')?.remove(); }")
internal fun online(): Boolean = js("navigator.onLine")

/** Móvil o tableta: táctil y sin ratón. El iPad se presenta como un Mac, pero con pantalla táctil. */
internal fun isTouchDevice(): Boolean = js(
    "matchMedia('(pointer: coarse)').matches && !matchMedia('(any-pointer: fine) and (any-hover: hover)').matches || /iPhone|iPad|Android/.test(navigator.userAgent) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1)",
)
/** «iPhone-ab12cd»: fijo en este navegador, para que Navidrome no confunda dos aparatos iguales. */
internal fun deviceTag(): String = js("globalThis.nazmoAparato()")
/** Margen de abajo (puntos) para la rayita de inicio del iPhone; 0 en lo demás y con el teclado abierto. */
internal fun bottomMargin(): Double = js("globalThis.nazmoMargen()")
internal fun setFullscreen(on: Boolean): Unit = js(
    "{ (on ? document.documentElement.requestFullscreen?.() : (document.fullscreenElement && document.exitFullscreen()))?.catch?.(() => {}); }",
)
internal fun fixedServerUrl(): String = js("(globalThis.NAZMO_SERVIDOR ? new URL('navidrome', document.baseURI).href : '')")
internal fun fixedAurralUrl(): String = js("(globalThis.AURRAL === 'true' ? new URL('aurral', document.baseURI).href : '')")
internal fun fixedReviewUrl(): String = js("(globalThis.NAZMO_REVISOR === 'true' ? new URL('revisar', document.baseURI).href : '')")
internal fun currentYear(): Int = js("new Date().getFullYear()")
internal fun currentHour(): Int = js("new Date().getHours()")
internal fun currentDayOfYear(): Int = js("(() => { const d = new Date(); return Math.round((Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()) - Date.UTC(d.getFullYear(), 0, 0)) / 864e5); })()")
