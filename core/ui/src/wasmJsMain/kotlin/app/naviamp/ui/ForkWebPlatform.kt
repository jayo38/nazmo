@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package app.naviamp.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import org.jetbrains.skia.Image as SkiaImage

internal actual suspend fun platformCoverArtBytes(url: String): ByteArray? = loadNaviampCoverArtBytes(url)

internal actual fun decodePlatformCoverArt(bytes: ByteArray, targetSidePx: Int): NaviampDecodedCoverArt? = runCatching {
    naviampDecodedCoverArt(SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap(), targetSidePx)
}.getOrNull()

private fun formatDate(millis: Double, time: Boolean, zone: String?): String = js(
    "new Date(millis).toLocaleString(undefined, Object.assign({dateStyle:'medium'}, time ? {timeStyle:'short'} : {}, zone ? {timeZone:zone} : {}))",
)

@Composable
internal actual fun formatNaviampDateTime(epochMillis: Long, includeTime: Boolean, timeZoneId: String?): String =
    formatDate(epochMillis.toDouble(), includeTime, timeZoneId)

/** Compose lee navigator.languages; aquí se tapa con el idioma elegido y se quita al volver al del sistema. */
private fun overrideLanguage(tag: String?): Unit = js(
    """{
        if (tag) {
            Object.defineProperty(navigator, 'languages', { value: [tag], configurable: true });
            Object.defineProperty(navigator, 'language', { value: tag, configurable: true });
        } else { delete navigator.languages; delete navigator.language; }
    }""",
)

actual fun createNaviampLocaleEffect(): NaviampLocaleEffect = object : NaviampLocaleEffect {
    override fun applyLanguage(languageTag: String?) = overrideLanguage(languageTag)

    @Composable
    override fun nativeLocaleRevision(): Any? = null
}

internal actual fun naviampInstalledFonts(): NaviampInstalledFonts? = null

internal actual fun naviampSystemFontFamily(weights: List<FontWeight>): FontFamily = FontFamily.SansSerif

private fun prefersReducedMotion(): Boolean = js("matchMedia('(prefers-reduced-motion: reduce)').matches")

private object WebReducedMotionSource : NaviampReducedMotionSource {
    override val reduced: Boolean get() = prefersReducedMotion()
    override fun observe(onChange: () -> Unit): () -> Unit = {}
}

@Composable
internal actual fun rememberNaviampPlatformReducedMotionSource(): NaviampReducedMotionSource? = WebReducedMotionSource

/** El visualizador queda para después: la primera prueba no lo dibuja. */
@Composable
internal actual fun PlatformLiveVisualizerSurface(
    coverArtUrl: String?,
    bandsProvider: () -> List<Float>,
    visualizer: NaviampVisualizer,
    visualizerColors: NaviampPlayerColors,
    active: Boolean,
    tempoBpm: Int?,
    colors: NaviampColors,
    lyricStage: LyricMirrorTunnelStage,
    modifier: Modifier,
) = Unit
