package app.naviamp.presentation

import app.naviamp.domain.StreamRequest
import app.naviamp.domain.playback.ForkDirectUrlPlaybackEngine
import app.naviamp.domain.provider.MediaProvider

/** Baja la canción o la muestra con la sesión del servidor y devuelve una dirección que el navegador puede abrir. */
internal suspend fun ForkDirectUrlPlaybackEngine.forkTemporaryUrl(provider: MediaProvider, request: StreamRequest): String =
    forkTemporaryUrl { write ->
        val complete = provider.streamTrackBytes(
            request, null, false,
            onResponse = { check(it.statusCode in 200..299) { "HTTP ${it.statusCode}" } },
            writeChunk = { bytes, count -> write(bytes, count) },
        )
        check(complete) { "El servidor no envió la canción" }
    }
