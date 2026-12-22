package app.naviamp.provider.aurral

import app.naviamp.domain.StreamRequest
import app.naviamp.domain.provider.DiscoveryPreviewTrackPrefix
import app.naviamp.domain.provider.ForkAurralPreview
import app.naviamp.domain.provider.MediaProvider
import app.naviamp.domain.provider.ProviderMediaByteResponse

/**
 * Muestras de Aurral, tanto si acompaña a Navidrome como si es el servidor principal. Las que se buscan por artista y
 * título (y los archivos en revisión) necesitan la sesión de Aurral; las que traen número de Deezer, no.
 */
internal fun forkAurralSampleTransport(provider: MediaProvider, discovery: AurralDiscoveryClient): MediaProvider =
    object : MediaProvider by provider {
        override val requiresAuthenticatedPlaybackTransport = true
        override suspend fun streamTrackBytes(
            request: StreamRequest,
            rangeHeader: String?,
            headOnly: Boolean,
            onResponse: suspend (ProviderMediaByteResponse) -> Unit,
            writeChunk: suspend (bytes: ByteArray, count: Int) -> Unit,
        ): Boolean {
            val id = request.trackId.value.removePrefix(DiscoveryPreviewTrackPrefix)
            return if (ForkAurralPreview.handles(id))
                discovery.forkPreviewStream(id, rangeHeader, headOnly, onResponse, writeChunk)
            else provider.streamTrackBytes(request, rangeHeader, headOnly, onResponse, writeChunk)
        }
    }
