package app.naviamp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.naviamp.domain.provider.ForkAurralLoginBlock
import app.naviamp.domain.provider.providerDescriptor
import app.naviamp.domain.settings.ConnectionFormState
import app.naviamp.domain.settings.ForkWebDefaults
import app.naviamp.domain.source.SubsonicAuthApiKey

/**
 * v74: entrar con lo mínimo (dirección, usuario y contraseña) y un solo botón de color. Todo lo demás está
 * en [options], el formulario de siempre, detrás de «Más opciones». Recibe cómo volver de ahí.
 */
@Composable
internal fun ForkLoginForm(
    form: ConnectionFormState,
    colors: NaviampColors,
    isConnecting: Boolean,
    status: String?,
    statusIsError: Boolean,
    errorOccurrence: Long,
    onFormChanged: (ConnectionFormState) -> Unit,
    onConnect: () -> Unit,
    onCancel: (() -> Unit)?,
    modifier: Modifier = Modifier,
    options: @Composable (back: () -> Unit) -> Unit,
) {
    var optionsOpen by rememberSaveable { mutableStateOf(false) }
    // Con clave de API no hay usuario ni contraseña que pedir aquí.
    if (optionsOpen || form.authenticationMode == SubsonicAuthApiKey) {
        options {
            optionsOpen = false
            if (form.authenticationMode == SubsonicAuthApiKey)
                onFormChanged(form.copy(authenticationMode = app.naviamp.domain.source.SubsonicAuthToken, apiKey = ""))
        }
        return
    }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val askAddress = !ForkWebDefaults.fixedServer && providerDescriptor(form.providerId).fixedServerUrl == null
    val block = ForkAurralLoginBlock.parse(status.takeIf { statusIsError })
    NaviampSystemBackHandler(enabled = onCancel != null && !isConnecting) { onCancel?.invoke() }
    Column(modifier.fillMaxWidth().widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        onCancel?.let { cancel ->
            TextButton(onClick = cancel, enabled = !isConnecting, modifier = Modifier.testTag(ConnectionBackButtonTestTag)) {
                Text("‹ Volver", color = colors.primaryText, fontSize = 17.sp)
            }
        }
        Text("Entra en tu música", color = colors.primaryText, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(
            if (askAddress) "Escribe estos tres datos y pulsa «Entrar». Te los da quien lleva tu servidor de música."
            else "Escribe tu usuario y tu contraseña y pulsa «Entrar».",
            color = colors.secondaryText, fontSize = 16.sp,
        )
        if (statusIsError && !status.isNullOrBlank())
            ConnectionErrorCard(localizedConnectionStatus(status), errorOccurrence, if (block != null) "Aurral" else "No se ha podido entrar")
        if (askAddress) NaviampTextField(
            value = form.serverUrl,
            onValueChange = { onFormChanged(form.copy(serverUrl = it)) },
            label = "Dirección (ejemplo: musica.com)",
            colors = colors,
            inputKind = NaviampTextInputKind.Url,
            imeAction = ImeAction.Next,
            onImeAction = { focus.moveFocus(FocusDirection.Next) },
            modifier = Modifier.fillMaxWidth().testTag(ConnectionServerUrlFieldTestTag),
        )
        NaviampTextField(
            value = form.username,
            onValueChange = { onFormChanged(form.copy(username = it)) },
            label = "Usuario",
            colors = colors,
            inputKind = NaviampTextInputKind.Technical,
            imeAction = ImeAction.Next,
            onImeAction = { focus.moveFocus(FocusDirection.Next) },
            modifier = Modifier.fillMaxWidth().testTag(ConnectionUsernameFieldTestTag),
        )
        NaviampTextField(
            value = form.password,
            onValueChange = { onFormChanged(form.copy(password = it)) },
            label = "Contraseña",
            colors = colors,
            isPassword = true,
            imeAction = ImeAction.Done,
            onImeAction = { keyboard?.hide(); if (!isConnecting) onConnect() },
            modifier = Modifier.fillMaxWidth().testTag(ConnectionPasswordFieldTestTag),
        )
        Button(
            onClick = { keyboard?.hide(); onConnect() },
            enabled = !isConnecting,
            shape = RoundedCornerShape(30.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.accent, contentColor = colors.onAccent,
                disabledContainerColor = colors.controlSurface, disabledContentColor = colors.primaryText,
            ),
            modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).testTag(ConnectionConnectButtonTestTag),
        ) {
            Text(if (isConnecting) "Un momento…" else "Entrar", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Text(
            (if (askAddress) "Vale Navidrome, Subsonic o Jellyfin: Nazmo lo reconoce solo. " else "") +
                "Si hay Aurral, se probará en él esta misma cuenta.",
            color = colors.secondaryText, fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 4.dp))
        TextButton(onClick = { optionsOpen = true }, enabled = !isConnecting, modifier = Modifier.testTag(ConnectionAdvancedActionTestTag)) {
            Text(if (askAddress) "Otro servidor o más opciones" else "Más opciones", color = colors.secondaryText, fontSize = 15.sp)
        }
    }
}
