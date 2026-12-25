@file:OptIn(ExperimentalWasmJsInterop::class)

package app.naviamp.web

import app.naviamp.domain.cache.AudioByteStore
import app.naviamp.domain.cache.AudioByteWriter
import app.naviamp.domain.cache.StoredAudioBytes
import app.naviamp.presentation.NaviampCoreMutableSettingsValueStore
import app.naviamp.storage.StorageAudioDirectory
import kotlinx.coroutines.await

internal object WebSettingsStore : NaviampCoreMutableSettingsValueStore {
    override fun read(key: String): String? = storageRead(key)
    override fun write(key: String, value: String) = storageWrite(key, value)
    override fun remove(key: String) = storageRemove(key)
}

/** Canciones guardadas dentro del navegador (IndexedDB). */
internal class WebAudioByteStore(private val directory: String) : AudioByteStore {
    override fun audioFilePath(fileName: String): String = "$directory/$fileName"

    override suspend fun writeAudioBytes(
        temporaryFileName: String,
        errorMessage: String,
        writeBytes: suspend (AudioByteWriter) -> String,
    ): StoredAudioBytes {
        val parts = nazmoArchivos.empezar()
        val path = audioFilePath(writeBytes { bytes, count -> if (count > 0) nazmoArchivos.anadir(parts, bytes.toJsBytes(count)) })
        val size = nazmoArchivos.terminar(parts, path).await<JsNumber>().toDouble().toLong()
        return StoredAudioBytes(path, size)
    }

    override fun deleteAudioBytes(filePath: String) { nazmoArchivos.borrar(filePath) }
}

internal fun webAudioDirectory(path: String) = StorageAudioDirectory(
    path = path,
    byteStore = WebAudioByteStore(path),
    regularFileExists = nazmoArchivos::existe,
    deleteFile = nazmoArchivos::borrar,
    fileUri = { "nazmo-archivo:$it" },
)
