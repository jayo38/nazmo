package app.naviamp.ui

import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.naviamp.domain.provider.ForkAccount
import app.naviamp.domain.provider.ForkAccountList
import app.naviamp.domain.provider.ForkAccountRules
import app.naviamp.domain.provider.ForkAdmin
import app.naviamp.domain.provider.ForkAdminException
import app.naviamp.domain.provider.ForkAdminStep
import app.naviamp.domain.provider.ForkWebState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val ListenBrainzSignUp = "https://musicbrainz.org/register"
private const val ListenBrainzToken = "https://listenbrainz.org/settings/"

/** Nazmo (v75): Ajustes → Administrador. Las contraseñas solo viven en esta pantalla mientras se escriben. */
@Composable
internal fun ForkAdminSettings(colors: NaviampColors) {
    var list by remember { mutableStateOf<ForkAccountList?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var web by remember { mutableStateOf<ForkWebState?>(null) }
    LaunchedEffect(reload) {
        val service = ForkAdmin.service() ?: return@LaunchedEffect
        try {
            list = service.accounts()
            problem = null
        } catch (error: ForkAdminException) {
            problem = error.message
        }
    }
    ForkAdminNewAccount(colors, list) { reload++ }
    ForkAdminAccounts(colors, list, problem) { reload++ }
    if (list?.aurral == true) ForkAdminOwnPassword(colors)
    ForkAdminWeb(colors, web) { web = it }
    ForkAdminLinks(colors, web)
}

@Composable
private fun ForkAdminNewAccount(colors: NaviampColors, list: ForkAccountList?, onDone: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var tokenOwner by remember { mutableStateOf<String?>(null) }
    val job = rememberForkAdminJob()
    val uri = LocalUriHandler.current
    ForkAdminCard("Crear una cuenta", "Se crea a la vez en Navidrome y en Aurral, con la misma contraseña.", colors) {
        if (!open) {
            ForkAdminResult(job, colors)
            ForkAdminButton("Crear una cuenta", colors, tag = "admin_new") { job.clear(); open = true }
            return@ForkAdminCard
        }
        NaviampTextField(value = name, onValueChange = { name = it.trim() }, label = "Nombre (sin espacios ni acentos)", colors = colors,
            inputKind = NaviampTextInputKind.Technical, modifier = Modifier.fillMaxWidth().testTag("admin_name"))
        NaviampTextField(value = password, onValueChange = { password = it }, label = "Contraseña (${ForkAccountRules.MinPassword} o más)", colors = colors,
            isPassword = true, modifier = Modifier.fillMaxWidth().testTag("admin_password"))
        ForkAdminText("ListenBrainz aprende los gustos de esa persona. Es opcional: puedes dejarlo vacío.", colors)
        ForkAdminButton("1. Abrir: crear su cuenta de ListenBrainz", colors, main = false) { uri.openUri(ListenBrainzSignUp) }
        ForkAdminButton("2. Abrir: copiar su token", colors, main = false) { uri.openUri(ListenBrainzToken) }
        ForkAdminText("Ojo: en esas páginas tiene que estar abierta la cuenta de esa persona, no la tuya. Si sale la tuya, cierra sesión allí.", colors)
        NaviampTextField(value = token, onValueChange = { token = it.trim(); tokenOwner = null }, label = "3. Pega aquí el token", colors = colors,
            inputKind = NaviampTextInputKind.Technical, modifier = Modifier.fillMaxWidth().testTag("admin_token"))
        tokenOwner?.let { owner ->
            val other = list?.accounts?.firstOrNull { it.listenBrainz.equals(owner, true) }?.name
            ForkAdminText("Ese token es de «$owner»." + (other?.let { " ¡Ya la usa $it! Se mezclarían los gustos de los dos." } ?: "") +
                " Si está bien, pulsa otra vez el botón.", colors, strong = true)
        }
        ForkAdminResult(job, colors)
        val problem = ForkAccountRules.nameProblem(name) ?: ForkAccountRules.passwordProblem(password)
        ForkAdminButton(if (job.busy) "Un momento…" else "Crear la cuenta", colors, enabled = !job.busy, tag = "admin_create") {
            if (problem != null) return@ForkAdminButton job.fail(problem)
            job.run {
                val service = ForkAdmin.service() ?: throw ForkAdminException("Entra antes en tu servidor")
                if (token.isNotEmpty() && tokenOwner == null) {
                    // Primero se dice de quién es: es fácil copiar sin querer el de uno mismo.
                    tokenOwner = service.listenBrainzUser(token) ?: throw ForkAdminException("Ese token no vale. Cópialo entero")
                    return@run emptyList()
                }
                service.create(name, password, token).also {
                    open = false; name = ""; password = ""; token = ""; tokenOwner = null
                    onDone()
                }
            }
        }
        ForkAdminButton("Cancelar", colors, main = false, enabled = !job.busy) {
            open = false; name = ""; password = ""; token = ""; tokenOwner = null; job.clear()
        }
    }
}

@Composable
private fun ForkAdminAccounts(colors: NaviampColors, list: ForkAccountList?, problem: String?, onChanged: () -> Unit) {
    var selected by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    val job = rememberForkAdminJob()
    fun close() { selected = null; deleting = false; password = "" }
    ForkAdminCard("Cuentas", "Pulsa una para cambiar su contraseña o borrarla.", colors) {
        ForkAdminResult(job, colors)
        (problem ?: list?.aurralProblem)?.let { ForkAdminText(it, colors, strong = true) }
        if (list == null) {
            if (problem == null) ForkAdminText("Cargando…", colors) else ForkAdminButton("Probar otra vez", colors, main = false, onClick = onChanged)
            return@ForkAdminCard
        }
        if (!list.aurral) ForkAdminText("Aurral no está conectado: solo se ven y se crean las de Navidrome.", colors)
        list.accounts.forEach { account ->
            val open = selected == account.name
            Column(Modifier.fillMaxWidth()
                .forkSoftClick(enabled = !account.admin && !job.busy) { job.clear(); val again = open; close(); if (!again) selected = account.name }
                .padding(vertical = 8.dp).testTag("admin_account_${account.name}")) {
                Text(account.name, color = colors.primaryText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(account.place(list), color = colors.secondaryText, fontSize = 14.sp)
            }
            if (!open) return@forEach
            if (deleting) {
                ForkAdminText("Se borrará «${account.name}» de Navidrome y de Aurral, con sus listas y sus me gusta. No se puede deshacer. La música no se borra.", colors, strong = true)
                ForkAdminButton(if (job.busy) "Un momento…" else "Sí, borrar a ${account.name}", colors, enabled = !job.busy, danger = true) {
                    job.run { service().delete(account.name).also { close(); onChanged() } }
                }
                ForkAdminButton("No, dejarla", colors, main = false, enabled = !job.busy) { close() }
            } else {
                NaviampTextField(value = password, onValueChange = { password = it }, label = "Contraseña nueva (${ForkAccountRules.MinPassword} o más)", colors = colors,
                    isPassword = true, modifier = Modifier.fillMaxWidth())
                ForkAdminButton(if (job.busy) "Un momento…" else "Cambiar la contraseña", colors, enabled = !job.busy) {
                    ForkAccountRules.passwordProblem(password)?.let { return@ForkAdminButton job.fail(it) }
                    job.run { service().setPassword(account.name, password).also { close(); onChanged() } }
                }
                ForkAdminButton("Borrar esta cuenta", colors, main = false, enabled = !job.busy) { deleting = true }
            }
        }
    }
}

private fun ForkAccount.place(list: ForkAccountList): String = when {
    admin -> "Administrador"
    !list.aurral || list.aurralProblem != null -> "Navidrome"
    inNavidrome && inAurral -> "Navidrome y Aurral" + (listenBrainz?.let { " · ListenBrainz: $it" } ?: "")
    inNavidrome -> "Solo en Navidrome. Al cambiar la contraseña se crea en Aurral"
    else -> "Solo en Aurral. Al cambiar la contraseña se crea en Navidrome"
}

@Composable
private fun ForkAdminOwnPassword(colors: NaviampColors) {
    var open by remember { mutableStateOf(false) }
    var navidrome by remember { mutableStateOf("") }
    var aurral by remember { mutableStateOf("") }
    val job = rememberForkAdminJob()
    ForkAdminCard("Tu contraseña", "Pone en Navidrome la misma que ya tienes en Aurral. Así solo te aprendes una.", colors) {
        if (!open) {
            ForkAdminResult(job, colors)
            ForkAdminButton("Igualar mi contraseña", colors, main = false) { job.clear(); open = true }
            return@ForkAdminCard
        }
        ForkAdminText("Después tendrás que volver a entrar con la nueva en todos tus aparatos.", colors)
        NaviampTextField(value = navidrome, onValueChange = { navidrome = it }, label = "La de ahora en Navidrome", colors = colors, isPassword = true, modifier = Modifier.fillMaxWidth())
        NaviampTextField(value = aurral, onValueChange = { aurral = it }, label = "La de Aurral", colors = colors, isPassword = true, modifier = Modifier.fillMaxWidth())
        ForkAdminResult(job, colors)
        ForkAdminButton(if (job.busy) "Un momento…" else "Igualar", colors, enabled = !job.busy) {
            job.run {
                service().matchOwnPassword(navidrome, aurral)
                open = false; navidrome = ""; aurral = ""
                listOf(ForkAdminStep("Contraseña cambiada. Ahora ve a Ajustes, edita tu servidor y escribe la nueva", true))
            }
        }
        ForkAdminButton("Cancelar", colors, main = false, enabled = !job.busy) { open = false; navidrome = ""; aurral = ""; job.clear() }
    }
}

@Composable
private fun ForkAdminWeb(colors: NaviampColors, state: ForkWebState?, onState: (ForkWebState?) -> Unit) {
    val job = rememberForkAdminJob()
    var problem by remember { mutableStateOf<String?>(null) }
    var check by remember { mutableIntStateOf(0) }
    var updating by remember { mutableStateOf(false) }
    LaunchedEffect(check) {
        // Mientras se actualiza se pregunta cada 4 s; al reiniciarse puede fallar algún intento.
        var failures = 0
        while (true) {
            try {
                val next = (ForkAdmin.service() ?: return@LaunchedEffect).webState()
                onState(next)
                problem = next.error
                if (!next.working) { updating = false; return@LaunchedEffect }
                updating = true
                failures = 0
            } catch (error: ForkAdminException) {
                if (!updating || ++failures > 5) {
                    updating = false
                    problem = error.message
                    onState(null)
                    return@LaunchedEffect
                }
            }
            delay(4_000)
        }
    }
    ForkAdminCard("Nazmo Web", when {
        state == null -> "La página de Nazmo en tu servidor."
        state.working -> "Actualizando… Tarda un minuto o dos."
        state.latest == null -> "Tienes la ${state.version}. No he podido mirar si hay otra más nueva."
        state.outdated -> "Tienes la ${state.version} y ya está la ${state.latest}."
        else -> "Tienes la ${state.version}, la última."
    }, colors) {
        problem?.let { ForkAdminText(it, colors, strong = true) }
        ForkAdminResult(job, colors)
        if (state?.outdated == true) ForkAdminButton(if (state.working) "Actualizando…" else "Actualizar", colors, enabled = !job.busy && !state.working) {
            job.run { service().updateWeb(); updating = true; onState(state.copy(working = true)); check++; emptyList() }
        }
        if (state != null) ForkAdminButton("Reiniciar", colors, main = false, enabled = !job.busy && !state.working) {
            job.run { service().restartWeb(); listOf(ForkAdminStep("Reiniciada", true)) }
        }
        ForkAdminButton("Mirar otra vez", colors, main = false, enabled = !job.busy && state?.working != true) { job.clear(); check++ }
    }
}

@Composable
private fun ForkAdminLinks(colors: NaviampColors, web: ForkWebState?) {
    val uri = LocalUriHandler.current
    val page = (ForkAdmin.service()?.aurralPage ?: web?.aurralUrl)?.trimEnd('/')
    ForkAdminCard("Accesos directos", "Se abren en el navegador, en el apartado justo.", colors) {
        if (page != null) {
            ForkAdminButton("Aurral: ListenBrainz y Spotify", colors, main = false) { uri.openUri("$page/?settings=listening") }
            ForkAdminButton("Aurral: cuentas y permisos", colors, main = false) { uri.openUri("$page/?settings=users") }
            ForkAdminButton("Aurral: descargas", colors, main = false) { uri.openUri("$page/?settings=downloads") }
        }
        ForkAdminButton("ListenBrainz: crear cuenta", colors, main = false) { uri.openUri(ListenBrainzSignUp) }
        ForkAdminButton("ListenBrainz: copiar el token", colors, main = false) { uri.openUri(ListenBrainzToken) }
    }
}

// ---------- piezas ----------
private class ForkAdminJob(private val launch: (suspend () -> Unit) -> Unit) {
    var busy by mutableStateOf(false)
        private set
    var steps by mutableStateOf<List<ForkAdminStep>>(emptyList())
        private set

    fun service() = ForkAdmin.service() ?: throw ForkAdminException("Entra antes en tu servidor")
    fun clear() { steps = emptyList() }
    fun fail(message: String) { steps = listOf(ForkAdminStep(message, false)) }

    fun run(work: suspend ForkAdminJob.() -> List<ForkAdminStep>) {
        if (busy) return
        busy = true
        clear()
        launch {
            try {
                steps = work()
            } catch (error: CancellationException) {
                throw error
            } catch (error: ForkAdminException) {
                fail(error.message.orEmpty())
            } finally {
                busy = false
            }
        }
    }
}

@Composable
private fun rememberForkAdminJob(): ForkAdminJob {
    val scope = rememberCoroutineScope()
    return remember { ForkAdminJob { work -> scope.launch { work() } } }
}

@Composable
private fun ForkAdminResult(job: ForkAdminJob, colors: NaviampColors) {
    if (job.steps.isEmpty()) return
    // Al acabar, la tarjeta se encoge y el resultado podía quedar fuera de la pantalla.
    val place = remember { BringIntoViewRequester() }
    LaunchedEffect(job.steps) {
        withFrameNanos { }
        place.bringIntoView()
    }
    Column(Modifier.bringIntoViewRequester(place).padding(vertical = 4.dp)) {
        job.steps.forEach { step ->
            Text((if (step.ok) "✓ " else "✗ ") + step.name + (step.detail?.let { ": $it" } ?: ""),
                color = if (step.ok) colors.accent else Color(0xFFFF8A80), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ForkAdminCard(title: String, text: String, colors: NaviampColors, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.forkGlobe().widthIn(max = 640.dp).padding(horizontal = 14.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, color = colors.primaryText, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        ForkAdminText(text, colors)
        content()
    }

@Composable
private fun ForkAdminText(text: String, colors: NaviampColors, strong: Boolean = false) =
    Text(text, color = if (strong) colors.primaryText else colors.secondaryText, fontSize = 15.sp, lineHeight = 20.sp)

/** Uno de color por tarjeta: el que hay que pulsar. */
@Composable
private fun ForkAdminButton(text: String, colors: NaviampColors, main: Boolean = true, enabled: Boolean = true, danger: Boolean = false,
    tag: String? = null, onClick: () -> Unit) = Button(
    onClick = onClick, enabled = enabled, shape = RoundedCornerShape(28.dp),
    colors = ButtonDefaults.buttonColors(
        containerColor = if (danger) Color(0xFFC62828) else if (main) colors.accent else Color.White.copy(alpha = 0.12f),
        contentColor = if (danger) Color.White else if (main) colors.onAccent else colors.primaryText,
        disabledContainerColor = colors.controlSurface, disabledContentColor = colors.primaryText,
    ),
    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).then(if (tag != null) Modifier.testTag(tag) else Modifier),
) { Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
