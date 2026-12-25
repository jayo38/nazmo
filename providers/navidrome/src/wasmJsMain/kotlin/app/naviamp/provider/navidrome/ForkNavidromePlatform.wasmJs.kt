package app.naviamp.provider.navidrome

import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import io.ktor.client.plugins.HttpTimeout

// El certificado lo comprueba el navegador; la web no puede cambiarlo.
actual fun createDefaultNavidromeHttpClient(tlsSettings: NavidromeTlsSettings): NavidromeHttpClient =
    KtorNavidromeHttpClient(createDefaultNavidromeKtorClient(tlsSettings))

actual fun createScopedNavidromeKtorClient(tlsSettings: NavidromeTlsSettings): HttpClient =
    createDefaultNavidromeKtorClient(tlsSettings)

actual fun createDefaultNavidromeKtorClient(
    tlsSettings: NavidromeTlsSettings,
    onTlsChallenge: (NavidromeTlsChallengeEvent) -> Unit,
): HttpClient = HttpClient(Js) {
    expectSuccess = false
    install(HttpTimeout) { requestTimeoutMillis = NavidromeRequestTimeoutMillis }
}
