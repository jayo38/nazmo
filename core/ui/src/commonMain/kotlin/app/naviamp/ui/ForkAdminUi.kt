package app.naviamp.ui

import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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

private val WarningYellow = Color(0xFFFFC107)
private val AccountTints = listOf(0xFF3F6FB5, 0xFFB5533F, 0xFF2F8F83, 0xFFA8702A, 0xFFA34A6B, 0xFF5E7A34).map { Color(it) }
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
    val page = (ForkAdmin.service()?.aurralPage ?: web?.aurralUrl)?.trimEnd('/')
    ForkAdminAccounts(colors, list, problem, page) { reload++ }
    ForkAdminWeb(colors, web) { web = it }
    ForkAdminLinks(colors, page)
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
        ForkAdminAction(NaviampIcons.ExternalLink, "1. Crear su cuenta de ListenBrainz", colors) { uri.openUri(ListenBrainzSignUp) }
        ForkAdminAction(NaviampIcons.ExternalLink, "2. Copiar su token", colors) { uri.openUri(ListenBrainzToken) }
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
        ForkAdminAction(NaviampIcons.Close, "Cancelar", colors, enabled = !job.busy) {
            open = false; name = ""; password = ""; token = ""; tokenOwner = null; job.clear()
        }
    }
}

private enum class ForkAccountPanel { Actions, Password, Delete, Warning }

@Composable
private fun ForkAdminAccounts(colors: NaviampColors, list: ForkAccountList?, problem: String?, page: String?, onChanged: () -> Unit) {
    var selected by remember { mutableStateOf<String?>(null) }
    var panel by remember { mutableStateOf(ForkAccountPanel.Actions) }
    val job = rememberForkAdminJob()
    val uri = LocalUriHandler.current
    fun close() { selected = null }
    fun open(name: String, next: ForkAccountPanel) {
        job.clear()
        if (selected == name && panel == next) close() else { selected = name; panel = next }
    }
    ForkAdminCard("Cuentas", "Pulsa una para administrarla.", colors) {
        ForkAdminResult(job, colors)
        if (list == null) {
            problem?.let { ForkAdminNotice(it, colors) { ForkAdminAction(NaviampIcons.Refresh, "Probar otra vez", colors, onClick = onChanged) } }
                ?: ForkAdminText("Cargando…", colors)
            return@ForkAdminCard
        }
        (problem ?: list.aurralProblem)?.let {
            ForkAdminNotice(it, colors) {
                ForkAdminAction(NaviampIcons.Refresh, "Probar otra vez", colors, onClick = onChanged)
                if (page != null) ForkAdminAction(NaviampIcons.ExternalLink, "Abrir Aurral", colors) { uri.openUri(page) }
            }
        }
        if (!list.aurral) ForkAdminText("Aurral no está conectado: solo se ven y se crean las de Navidrome.", colors)
        // Metidas hacia dentro y más pequeñas: se ve que cuelgan de «Cuentas».
        Column(Modifier.padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            list.accounts.forEach { account ->
                val warning = account.warning(list)
                val opened = selected == account.name
                ForkAccountRow(account, list, warning != null, opened, colors, enabled = !job.busy,
                    onOpen = { open(account.name, if (account.admin) ForkAccountPanel.Warning else ForkAccountPanel.Actions) },
                    onWarning = { open(account.name, ForkAccountPanel.Warning) })
                if (opened) Column(Modifier.padding(start = 48.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (panel) {
                        ForkAccountPanel.Actions -> {
                            ForkAdminAction(NaviampIcons.Edit, "Cambiar la contraseña", colors, tag = "admin_change") { panel = ForkAccountPanel.Password }
                            ForkAdminAction(NaviampIcons.Trash, "Borrar la cuenta", colors, danger = true, tag = "admin_delete") { panel = ForkAccountPanel.Delete }
                        }
                        ForkAccountPanel.Password -> ForkPasswordForm("Cambiar", job, colors) { password ->
                            service().setPassword(account.name, password).also { close(); onChanged() }
                        }
                        ForkAccountPanel.Delete -> {
                            ForkAdminText("Se borrará de Navidrome y de Aurral, con sus listas y sus me gusta. No se puede deshacer. La música no se borra.", colors, strong = true)
                            ForkAdminButton(if (job.busy) "Un momento…" else "Sí, borrar a ${account.name}", colors, enabled = !job.busy, danger = true) {
                                job.run { service().delete(account.name).also { close(); onChanged() } }
                            }
                            ForkAdminAction(NaviampIcons.Close, "No, dejarla", colors, enabled = !job.busy) { close() }
                        }
                        ForkAccountPanel.Warning -> if (warning != null) ForkAdminNotice(warning, colors) {
                            when {
                                account.passwordsDiffer -> ForkOwnPasswordForm(job, colors, onChanged)
                                !account.admin -> ForkPasswordForm("Arreglar", job, colors) { password ->
                                    service().setPassword(account.name, password).also { close(); onChanged() }
                                }
                                // Las de administrador no se tocan desde aquí: se arreglan en la propia Aurral.
                                page != null -> ForkAdminAction(NaviampIcons.ExternalLink, "Abrir las cuentas de Aurral", colors) { uri.openUri("$page/?settings=users") }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Qué le pasa a esta cuenta y cómo se arregla; null si está bien. */
private fun ForkAccount.warning(list: ForkAccountList): String? = when {
    !list.aurral || list.aurralProblem != null -> null
    passwordsDiffer -> "Tu contraseña de Navidrome no es la misma que la de Aurral. Escribe las dos y quedará la de Aurral. Después tendrás que volver a entrar en tus aparatos."
    inNavidrome && inAurral -> null
    admin -> if (inNavidrome) "Esta cuenta de administrador no está en Aurral. Créala allí con el mismo nombre." else "Esta cuenta de administrador solo está en Aurral, no en Navidrome."
    inNavidrome -> "Solo está en Navidrome: no puede pedir música en Aurral. Ponle una contraseña y se creará en Aurral. Será la misma en los dos sitios."
    else -> "Solo está en Aurral: no puede entrar en Nazmo. Ponle una contraseña y se creará en Navidrome. Será la misma en los dos sitios."
}

@Composable
private fun ForkAccountRow(account: ForkAccount, list: ForkAccountList, warning: Boolean, opened: Boolean, colors: NaviampColors,
    enabled: Boolean, onOpen: () -> Unit, onWarning: () -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f).forkSoftClick(enabled = enabled && (!account.admin || warning), onClick = onOpen)
        .padding(vertical = 7.dp, horizontal = 4.dp).testTag("admin_account_${account.name}"), verticalAlignment = Alignment.CenterVertically) {
        // El mismo nombre, siempre el mismo color.
        val tint = AccountTints[account.name.lowercase().fold(0) { sum, letter -> (sum * 31 + letter.code) and 0xFFFF } % AccountTints.size]
        Box(Modifier.size(36.dp).background(if (account.admin) colors.accent else tint, CircleShape), contentAlignment = Alignment.Center) {
            Text(account.name.take(1).uppercase(), color = if (account.admin) colors.onAccent else Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(account.name, color = colors.primaryText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            account.detail(list)?.let { Text(it, color = colors.secondaryText, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (!account.admin) Icon(if (opened) NaviampIcons.ChevronUp else NaviampIcons.ChevronDown, contentDescription = null,
            tint = colors.secondaryText, modifier = Modifier.size(20.dp))
    }
    if (warning) Box(Modifier.size(44.dp).forkSoftClick(enabled = enabled, onClick = onWarning).testTag("admin_warning_${account.name}")
        .semantics { contentDescription = "Aviso de ${account.name}" }, contentAlignment = Alignment.Center) { ForkWarningSign(24.dp) }
}

private fun ForkAccount.detail(list: ForkAccountList): String? = when {
    admin -> "Administrador"
    listenBrainz != null -> "ListenBrainz: $listenBrainz"
    !list.aurral || list.aurralProblem != null -> null
    !inAurral -> "Solo en Navidrome"
    !inNavidrome -> "Solo en Aurral"
    else -> "Sin ListenBrainz"
}

@Composable
private fun ForkPasswordForm(button: String, job: ForkAdminJob, colors: NaviampColors, save: suspend ForkAdminJob.(String) -> List<ForkAdminStep>) {
    var password by remember { mutableStateOf("") }
    NaviampTextField(value = password, onValueChange = { password = it }, label = "Contraseña nueva (${ForkAccountRules.MinPassword} o más)", colors = colors,
        isPassword = true, modifier = Modifier.fillMaxWidth().testTag("admin_new_password"))
    ForkAdminButton(if (job.busy) "Un momento…" else button, colors, enabled = !job.busy) {
        ForkAccountRules.passwordProblem(password)?.let { return@ForkAdminButton job.fail(it) }
        job.run { save(password) }
    }
}

/** Solo sale mientras las dos contraseñas son distintas; una vez igualadas, desaparece. */
@Composable
private fun ForkOwnPasswordForm(job: ForkAdminJob, colors: NaviampColors, onDone: () -> Unit) {
    var navidrome by remember { mutableStateOf("") }
    var aurral by remember { mutableStateOf("") }
    NaviampTextField(value = navidrome, onValueChange = { navidrome = it }, label = "La de ahora en Navidrome", colors = colors, isPassword = true, modifier = Modifier.fillMaxWidth())
    NaviampTextField(value = aurral, onValueChange = { aurral = it }, label = "La de Aurral", colors = colors, isPassword = true, modifier = Modifier.fillMaxWidth())
    ForkAdminButton(if (job.busy) "Un momento…" else "Igualar", colors, enabled = !job.busy) {
        job.run {
            service().matchOwnPassword(navidrome, aurral)
            onDone()
            listOf(ForkAdminStep("Contraseña igualada. Vuelve a entrar en Nazmo con la de Aurral", true))
        }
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
        if (state != null) ForkAdminAction(NaviampIcons.Refresh, "Reiniciar", colors, enabled = !job.busy && !state.working) {
            job.run { service().restartWeb(); listOf(ForkAdminStep("Reiniciada", true)) }
        }
        ForkAdminAction(NaviampIcons.Search, "Buscar versión nueva", colors, enabled = !job.busy && state?.working != true) { job.clear(); check++ }
    }
}

@Composable
private fun ForkAdminLinks(colors: NaviampColors, page: String?) {
    val uri = LocalUriHandler.current
    ForkAdminCard("Accesos directos", "Se abren en el navegador, en el apartado justo.", colors) {
        if (page != null) {
            ForkAdminAction(NaviampIcons.ExternalLink, "Aurral: ListenBrainz y Spotify", colors) { uri.openUri("$page/?settings=listening") }
            ForkAdminAction(NaviampIcons.ExternalLink, "Aurral: cuentas y permisos", colors) { uri.openUri("$page/?settings=users") }
            ForkAdminAction(NaviampIcons.ExternalLink, "Aurral: descargas", colors) { uri.openUri("$page/?settings=downloads") }
        }
        ForkAdminAction(NaviampIcons.ExternalLink, "ListenBrainz: crear cuenta", colors) { uri.openUri(ListenBrainzSignUp) }
        ForkAdminAction(NaviampIcons.ExternalLink, "ListenBrainz: copiar el token", colors) { uri.openUri(ListenBrainzToken) }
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

/** Lo que no es el botón principal: una fila pequeña con su icono. */
@Composable
private fun ForkAdminAction(icon: ImageVector, text: String, colors: NaviampColors, enabled: Boolean = true, danger: Boolean = false,
    tag: String? = null, onClick: () -> Unit) {
    val tint = (if (danger) Color(0xFFFF8A80) else colors.primaryText).copy(alpha = if (enabled) 1f else 0.4f)
    Row(Modifier.fillMaxWidth().forkSoftClick(enabled = enabled, onClick = onClick).heightIn(min = 46.dp).padding(horizontal = 8.dp)
        .then(if (tag != null) Modifier.testTag(tag) else Modifier), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(text, color = tint, fontSize = 16.sp, modifier = Modifier.padding(start = 12.dp))
    }
}

/** Aviso amarillo con lo que pasa y, dentro, solo lo que lo arregla. */
@Composable
private fun ForkAdminNotice(text: String, colors: NaviampColors, fix: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().background(WarningYellow.copy(alpha = 0.12f), RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row { ForkWarningSign(20.dp); Text(text, color = colors.primaryText, fontSize = 15.sp, lineHeight = 20.sp, modifier = Modifier.padding(start = 10.dp)) }
        fix()
    }

@Composable
private fun ForkWarningSign(size: Dp) = Canvas(Modifier.size(size)) {
    val w = this.size.width
    val shape = Path().apply { moveTo(w * 0.5f, w * 0.12f); lineTo(w * 0.94f, w * 0.88f); lineTo(w * 0.06f, w * 0.88f); close() }
    drawPath(shape, WarningYellow)
    drawPath(shape, WarningYellow, style = Stroke(w * 0.1f, join = StrokeJoin.Round))
    drawLine(Color.Black, Offset(w * 0.5f, w * 0.38f), Offset(w * 0.5f, w * 0.62f), w * 0.1f, StrokeCap.Round)
    drawCircle(Color.Black, w * 0.06f, Offset(w * 0.5f, w * 0.78f))
}

/** Uno de color por tarjeta: el que hay que pulsar. */
@Composable
private fun ForkAdminButton(text: String, colors: NaviampColors, enabled: Boolean = true, danger: Boolean = false,
    tag: String? = null, onClick: () -> Unit) = Button(
    onClick = onClick, enabled = enabled, shape = RoundedCornerShape(28.dp),
    colors = ButtonDefaults.buttonColors(
        containerColor = if (danger) Color(0xFFC62828) else colors.accent,
        contentColor = if (danger) Color.White else colors.onAccent,
        disabledContainerColor = colors.controlSurface, disabledContentColor = colors.primaryText,
    ),
    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).then(if (tag != null) Modifier.testTag(tag) else Modifier),
) { Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
