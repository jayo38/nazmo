@file:OptIn(ExperimentalWasmJsInterop::class)

package app.naviamp.web

import app.naviamp.domain.settings.SettingsSyncDocument
import app.naviamp.domain.settings.SettingsSyncJson
import app.naviamp.presentation.NaviampCoreSettingsSyncConfiguration
import app.naviamp.presentation.NaviampCoreSettingsSyncPort
import kotlinx.coroutines.await

private const val Folder = "Descargas"

/** Copia de ajustes: el navegador baja el archivo o deja elegirlo; no hay carpetas ni copia automática. */
internal object WebSettingsDocuments : NaviampCoreSettingsSyncPort {
    private var chosen: String? = null
    override val available = true
    override fun configuration() = NaviampCoreSettingsSyncConfiguration(directoryPath = Folder)
    override fun saveConfiguration(configuration: NaviampCoreSettingsSyncConfiguration) = Unit
    override fun defaultDirectory() = Folder
    override suspend fun chooseDirectory(currentPath: String?, title: String): String? = Folder
    override suspend fun chooseDocument(currentPath: String?, title: String): String? {
        chosen = nazmoCopia.elegir().await<JsString?>()?.toString()
        return chosen?.let { "nazmo-ajustes.json" }
    }
    override suspend fun readDocumentFile(filePath: String): SettingsSyncDocument? =
        chosen?.let { runCatching { SettingsSyncJson.decode(it) }.getOrNull() }.also { chosen = null }
    override suspend fun readDocument(directoryPath: String): SettingsSyncDocument? =
        chooseDocument(directoryPath, "")?.let { readDocumentFile(it) }
    override suspend fun writeDocument(directoryPath: String, document: SettingsSyncDocument): String {
        nazmoCopia.bajar("nazmo-ajustes.json", SettingsSyncJson.encode(document))
        return "nazmo-ajustes.json"
    }
}
