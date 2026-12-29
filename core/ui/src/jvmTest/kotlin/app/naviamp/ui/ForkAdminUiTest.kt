@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package app.naviamp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import app.naviamp.domain.provider.ForkAccount
import app.naviamp.domain.provider.ForkAccountList
import app.naviamp.domain.provider.ForkAdmin
import app.naviamp.domain.provider.ForkAdminService
import app.naviamp.domain.provider.ForkAdminStep
import app.naviamp.domain.provider.ForkWebState
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ForkAdminUiTest {
    private val calls = mutableListOf<String>()
    private var differ = true
    private var amorInAurral = false

    @AfterTest fun reset() { ForkAdmin.service = { null } }

    private val service = object : ForkAdminService {
        override suspend fun accounts() = ForkAccountList(listOf(
            ForkAccount("admin", true, true, true, passwordsDiffer = differ),
            ForkAccount("amor", true, amorInAurral, false),
            ForkAccount("Andrea", true, true, false, "NunoNuno"),
            ForkAccount("Maite", true, true, false),
        ), true)
        override suspend fun create(name: String, password: String, listenBrainzToken: String) = emptyList<ForkAdminStep>()
        override suspend fun setPassword(name: String, password: String): List<ForkAdminStep> {
            calls += "clave $name"; amorInAurral = true
            return listOf(ForkAdminStep("Navidrome", true), ForkAdminStep("Aurral", true))
        }
        override suspend fun delete(name: String): List<ForkAdminStep> { calls += "borrar $name"; return emptyList() }
        override suspend fun listenBrainzUser(token: String): String? = null
        override suspend fun matchOwnPassword(navidromePassword: String, aurralPassword: String) { calls += "igualar"; differ = false }
        override val aurralPage = "https://aurral.example"
        override suspend fun webState() = ForkWebState("2.60", "2.61", null)
        override suspend fun updateWeb() = Unit
        override suspend fun restartWeb() = Unit
    }

    @Test fun warningsOpenTheirOwnFixAndGoAwayOnceFixed() = runDesktopComposeUiTest(width = 400, height = 1500) {
        ForkAdmin.service = { service }
        fun shot(name: String) {
            waitForIdle()
            val file = File("build/reports/fork-admin/$name.png").apply { parentFile.mkdirs() }
            ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", file)
        }
        setContent {
            Column(Modifier.fillMaxSize().background(Color(0xFF121212)).verticalScroll(rememberScrollState())) { ForkAdminSettings(NaviampColors.Dark) }
        }
        waitForIdle()
        shot("1-lista")
        // Sana: sin aviso, y al pulsarla salen sus dos órdenes.
        onAllNodesWithTag("admin_warning_Andrea").assertCount(0)
        onNodeWithTag("admin_account_Andrea").performClick()
        onNodeWithTag("admin_change").assertExists()
        shot("2-acciones")
        // El triángulo abre solo lo que arregla ese problema.
        onNodeWithTag("admin_warning_amor").performClick()
        onAllNodesWithTag("admin_delete").assertCount(0)
        onNodeWithTag("admin_new_password").performTextInput("clave-larga")
        shot("3-aviso")
        onNodeWithText("Arreglar").performScrollTo().performClick()
        waitForIdle()
        assertEquals(listOf("clave amor"), calls)
        onAllNodesWithTag("admin_warning_amor").assertCount(0)
        onNodeWithTag("admin_warning_admin").performScrollTo().performClick()
        shot("4-igualar")
        onNodeWithText("Igualar").performScrollTo().performClick()
        waitForIdle()
        onAllNodesWithTag("admin_warning_admin").assertCount(0)
        assertEquals("igualar", calls.last())
        shot("5-final")
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.assertCount(expected: Int) =
        assertEquals(expected, fetchSemanticsNodes().size)
}
