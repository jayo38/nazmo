package app.naviamp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import app.naviamp.domain.network.KtorSharedHttpClient
import app.naviamp.domain.network.SharedHttpClient
import app.naviamp.domain.settings.ApplicationUpdateChannel
import app.naviamp.ui.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class NaviampAvailableUpdate(
    val version: String,
    val name: String,
    val releaseUrl: String,
    /** Fork (Nazmo): descarga directa del APK (Android), instalador .msi y portable .exe (Windows). */
    val apkUrl: String? = null,
    val windowsUrl: String? = null,
    val windowsPortableUrl: String? = null,
)

fun interface NaviampApplicationUpdateChecker {
    suspend fun latestUpdate(
        currentVersion: String,
        channel: ApplicationUpdateChannel,
    ): NaviampAvailableUpdate?
}

class HttpNaviampApplicationUpdateChecker(
    private val client: SharedHttpClient,
) : NaviampApplicationUpdateChecker {
    override suspend fun latestUpdate(
        currentVersion: String,
        channel: ApplicationUpdateChannel,
    ): NaviampAvailableUpdate? = checkForNaviampUpdate(currentVersion, channel, client)
}

/** Update discovery is portable product behavior; every host gets the same checker by default. */
fun defaultNaviampApplicationUpdateChecker(): NaviampApplicationUpdateChecker =
    NaviampApplicationUpdateChecker { currentVersion, channel ->
        DefaultNaviampApplicationUpdateChecker.latestUpdate(currentVersion, channel)
    }

private val DefaultNaviampApplicationUpdateChecker by lazy {
    HttpNaviampApplicationUpdateChecker(KtorSharedHttpClient())
}

@Composable
fun NaviampApplicationUpdateEffect(
    enabled: Boolean,
    currentVersion: String,
    channel: ApplicationUpdateChannel,
    checker: NaviampApplicationUpdateChecker?,
) {
    // Fork (Nazmo): se comprueba siempre al abrir la app (y luego cada día), sin depender del canal.
    // v34: respeta el interruptor "Avisarme de las actualizaciones" (Ajustes → Experiencia).
    LaunchedEffect(enabled) {
        if (!enabled) return@LaunchedEffect
        while (true) {
            ForkUpdate.check(manual = false)
            delay(NaviampUpdateCheckIntervalMillis)
        }
    }
    ForkUpdateDialog()
}

/** Fork (Nazmo): "Hay una versión nueva. ¿Actualizar?" — descarga e instala sin pasar por GitHub. */
@Composable
fun ForkUpdateDialog() {
    val uriHandler = LocalUriHandler.current
    val forkDesktop = LocalNaviampWindowController.current != null
    val update = ForkUpdate.available
    if (ForkUpdate.dialogOpen && update != null) {
        NaviampPopupPresence()
        NaviampAlertDialog(
            onDismissRequest = { ForkUpdate.dialogOpen = false },
            title = { Text("Hay una versión nueva de Nazmo", fontSize = 20.sp) },
            text = {
                val forkProgress = ForkUpdate.progress
                if (forkProgress == null) {
                    Text(
                        "${update.name}\n\nTienes la ${ForkUpdate.currentVersion}. ¿Quieres actualizar ahora?",
                        fontSize = 17.sp,
                    )
                } else {
                    // v42: barra de progreso de la descarga, para ver que avanza.
                    androidx.compose.foundation.layout.Column(
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            if (forkProgress in 0..100) "Descargando… $forkProgress %" else "Descargando…",
                            fontSize = 18.sp,
                        )
                        if (forkProgress in 0..100) {
                            androidx.compose.material3.LinearProgressIndicator(
                                progress = { forkProgress / 100f },
                                color = NaviampColors.Dark.accent,
                                modifier = Modifier.fillMaxWidth().height(10.dp),
                            )
                        } else {
                            androidx.compose.material3.LinearProgressIndicator(
                                color = NaviampColors.Dark.accent,
                                modifier = Modifier.fillMaxWidth().height(10.dp),
                            )
                        }
                        Text("Puedes ocultar este aviso: la descarga sigue.", fontSize = 14.sp)
                    }
                }
            },
            confirmButton = {
                if (ForkUpdate.progress == null) {
                    TextButton(onClick = { ForkUpdate.install(update, forkDesktop) { uriHandler.openUri(it) } }) {
                        Text("Actualizar", fontSize = 18.sp)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { ForkUpdate.dialogOpen = false }) {
                    Text(if (ForkUpdate.progress == null) "Más tarde" else "Ocultar", fontSize = 18.sp)
                }
            },
        )
    }
}

@Composable
fun NaviampUpdateCheckEffect(
    enabled: Boolean,
    currentVersion: String,
    channel: ApplicationUpdateChannel,
    checker: NaviampApplicationUpdateChecker?,
    onUpdateAvailable: (NaviampAvailableUpdate) -> Unit,
) {
    LaunchedEffect(enabled, currentVersion, channel, checker) {
        if (!enabled || checker == null) return@LaunchedEffect
        while (true) {
            runCatching { checker.latestUpdate(currentVersion, channel) }
                .getOrNull()
                ?.let(onUpdateAvailable)
            delay(NaviampUpdateCheckIntervalMillis)
        }
    }
}

internal suspend fun checkForNaviampUpdate(
    currentVersion: String,
    channel: ApplicationUpdateChannel,
    client: SharedHttpClient,
): NaviampAvailableUpdate? {
    val body = client.get(
        NaviampLatestReleaseApiUrl,
        headers = mapOf("Accept" to "application/vnd.github+json"),
    ) ?: return null
    val release = Json.parseToJsonElement(body).jsonArray
        .map { it.jsonObject }
        .filterNot { it["draft"]?.jsonPrimitive?.booleanOrNull == true }
        .filter { channel == ApplicationUpdateChannel.Beta || it["prerelease"]?.jsonPrimitive?.booleanOrNull != true }
        .mapNotNull { candidate ->
            val tag = candidate["tag_name"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val version = tag.naviampVersion() ?: return@mapNotNull null
            Triple(candidate, tag, version)
        }
        .filter { (_, tag, _) -> isNewerNaviampVersion(tag, currentVersion) }
        .maxWithOrNull { a, b -> if (isNewerNaviampVersion(a.second, b.second)) 1 else if (isNewerNaviampVersion(b.second, a.second)) -1 else 0 }
        ?: return null
    val (releaseJson, tag) = release
    return NaviampAvailableUpdate(
        version = tag,
        name = releaseJson["name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: tag,
        releaseUrl = releaseJson["html_url"]?.jsonPrimitive?.content ?: NaviampReleasesUrl,
        apkUrl = releaseJson.forkAssetUrl(".apk"),
        windowsUrl = releaseJson.forkAssetUrl(".msi") ?: releaseJson.forkAssetUrl(".exe"),
        // v59: la Release lleva dos .exe (instalador y portable); coger el portable de verdad.
        windowsPortableUrl = releaseJson.forkAssetUrl("portable-windows-x64.exe") ?: releaseJson.forkAssetUrl(".exe"),
    )
}

private fun kotlinx.serialization.json.JsonObject.forkAssetUrl(extension: String): String? =
    (this["assets"] as? kotlinx.serialization.json.JsonArray).orEmpty()
        .mapNotNull { it as? kotlinx.serialization.json.JsonObject }
        .firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith(extension, ignoreCase = true) == true }
        ?.get("browser_download_url")?.jsonPrimitive?.content

internal fun isNewerNaviampVersion(candidate: String, current: String): Boolean {
    val candidateVersion = candidate.naviampVersion() ?: return false
    val currentVersion = current.naviampVersion() ?: return true
    // Fork (Nazmo): "v2.13.1-nz.054.1" > "v2.13.1-nz.054" > "v2.13.1-nz.053" > "2.13.1".
    // Se compara primero la base de Naviamp y luego los números de Nazmo (soporta parches .1, .2…).
    val numberCount = maxOf(candidateVersion.numbers.size, currentVersion.numbers.size)
    repeat(numberCount) { index ->
        val comparison = candidateVersion.numbers.getOrElse(index) { 0 }
            .compareTo(currentVersion.numbers.getOrElse(index) { 0 })
        if (comparison != 0) return comparison > 0
    }
    val candFork = candidateVersion.forkNumbers()
    val currFork = currentVersion.forkNumbers()
    val forkCount = maxOf(candFork.size, currFork.size)
    repeat(forkCount) { index ->
        val comparison = candFork.getOrElse(index) { 0 }
            .compareTo(currFork.getOrElse(index) { 0 })
        if (comparison != 0) return comparison > 0
    }
    return false
}

private fun NaviampVersion.forkNumbers(): List<Int> =
    prerelease.orEmpty().mapNotNull { it.toIntOrNull() }

fun defaultApplicationUpdateChannel(currentVersion: String): ApplicationUpdateChannel =
    if (currentVersion.naviampVersion()?.prerelease != null) {
        ApplicationUpdateChannel.Beta
    } else {
        ApplicationUpdateChannel.Stable
    }

private data class NaviampVersion(
    val numbers: List<Int>,
    val prerelease: List<String>?,
) : Comparable<NaviampVersion> {
    override fun compareTo(other: NaviampVersion): Int {
        val numberCount = maxOf(numbers.size, other.numbers.size)
        repeat(numberCount) { index ->
            val comparison = numbers.getOrElse(index) { 0 }.compareTo(other.numbers.getOrElse(index) { 0 })
            if (comparison != 0) return comparison
        }
        if (prerelease == null) return if (other.prerelease == null) 0 else 1
        if (other.prerelease == null) return -1
        repeat(maxOf(prerelease.size, other.prerelease.size)) { index ->
            val left = prerelease.getOrNull(index) ?: return -1
            val right = other.prerelease.getOrNull(index) ?: return 1
            val leftNumber = left.toIntOrNull()
            val rightNumber = right.toIntOrNull()
            val comparison = when {
                leftNumber != null && rightNumber != null -> leftNumber.compareTo(rightNumber)
                leftNumber != null -> -1
                rightNumber != null -> 1
                else -> left.compareTo(right)
            }
            if (comparison != 0) return comparison
        }
        return 0
    }
}

private fun String.naviampVersion(): NaviampVersion? {
    val value = trim().removePrefix("v").removePrefix("V").substringBefore('+')
    val numberText = value.substringBefore('-')
    val numbers = numberText.split('.').map { it.toIntOrNull() ?: return null }
    if (numbers.isEmpty()) return null
    val prerelease = value.substringAfter('-', missingDelimiterValue = "")
        .takeIf { it.isNotBlank() }
        ?.split('.', '-')
        ?.takeIf { parts -> parts.all { it.isNotBlank() } }
        ?: if ('-' in value) return null else null
    return NaviampVersion(numbers, prerelease)
}

const val NaviampReleasesUrl = "https://github.com/jayo38/nazmo/releases"
private const val NaviampLatestReleaseApiUrl = "https://api.github.com/repos/jayo38/nazmo/releases?per_page=30"
private const val NaviampUpdateCheckIntervalMillis = 24L * 60L * 60L * 1_000L
