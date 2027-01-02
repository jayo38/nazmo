package app.naviamp.android

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.naviamp.domain.settings.ForkPrefs
import kotlinx.coroutines.delay

/**
 * Nazmo (v74): aviso al abrir para que Android Auto enseñe Nazmo. Android Auto oculta las apps que no vienen
 * de Google Play hasta activar «Fuentes desconocidas», y ninguna app puede activarlo ni saber si lo está:
 * solo se pueden abrir sus ajustes y guiar.
 */
internal object ForkCarPrompt {
    const val AutoPackage = "com.google.android.projection.gearhead"
    private const val Key = "car_prompt"
    private const val Done = "listo"
    private const val StepPrefix = "paso"
    private const val WaitMillis = 7L * 24 * 60 * 60 * 1000

    fun due(context: Context): Boolean {
        if (!installed(context)) return false
        val saved = ForkPrefs.read(Key) ?: return true
        if (saved == Done) return false
        if (saved.startsWith(StepPrefix)) return true
        return System.currentTimeMillis() - (saved.toLongOrNull() ?: 0L) > WaitMillis
    }

    fun never() = ForkPrefs.write(Key, Done)
    fun saveStep(step: Int) = ForkPrefs.write(Key, StepPrefix + step)
    fun savedStep(): Int = ForkPrefs.read(Key)?.takeIf { it.startsWith(StepPrefix) }?.removePrefix(StepPrefix)?.toIntOrNull() ?: 0
    fun later() = ForkPrefs.write(Key, System.currentTimeMillis().toString())

    /** Android trae un hueco («-stub») aunque nunca se haya usado Android Auto: ese no cuenta. */
    private fun installed(context: Context): Boolean = runCatching {
        val info = context.packageManager.getPackageInfo(AutoPackage, 0)
        info.applicationInfo?.enabled == true && info.versionName?.endsWith("-stub") != true
    }.getOrDefault(false)

    /** Los ajustes de Android Auto; si este móvil no deja, su ficha en los ajustes de Android. */
    fun openSettings(context: Context): Boolean {
        val direct = listOf(
            Intent.ACTION_APPLICATION_PREFERENCES,
            "com.android.settings.action.IA_SETTINGS",
            "com.android.settings.action.SETTINGS",
        ).flatMap { action ->
            context.packageManager.queryIntentActivities(Intent(action).setPackage(AutoPackage), PackageManager.MATCH_DEFAULT_ONLY)
                .filter { it.activityInfo.exported }
                .map { Intent(action).setClassName(AutoPackage, it.activityInfo.name) }
        }
        val page = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", AutoPackage, null))
        return (direct + page).any { runCatching { context.startActivity(it) }.isSuccess }
    }
}

/** Una pantalla de la guía: qué hacer, y el botón que lleva justo allí. */
private data class CarStep(val title: String, val text: String, val button: String, val hint: String = "")

private val CarSteps = listOf(
    CarStep("¿Usar Nazmo en el coche?", "Hay que dar permiso una sola vez. Son dos pasos y te voy guiando.", "Sí"),
    CarStep("Paso 1 de 2", "Baja del todo y toca 10 veces donde pone «Versión». Si pregunta, acepta. Después vuelve aquí.",
        "Ir al paso 1", "Baja del todo y toca 10 veces «Versión»"),
    CarStep("Paso 2 de 2", "Arriba, toca los tres puntos ⋮ y «Ajustes para desarrolladores». Activa «Fuentes desconocidas» y vuelve aquí.",
        "Ir al paso 2", "Toca ⋮ → Ajustes para desarrolladores → Fuentes desconocidas"),
    CarStep("¡Listo!", "Conecta el móvil al coche y abre Nazmo en su pantalla.", "Terminar"),
)

/**
 * Guía de Android Auto, paso a paso. No se puede saber si lo de allí se ha hecho: se pasa al paso siguiente
 * al volver, y «Repetir el paso anterior» lleva atrás.
 */
@Composable
internal fun ForkCarPromptHost(ready: Boolean) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val hints = remember { ForkCarHints(context.applicationContext) }
    var step by rememberSaveable { mutableStateOf(-1) }
    var away by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(ready) {
        if (!ready || step >= 0) return@LaunchedEffect
        // Que Inicio termine de salir antes de preguntar.
        delay(1_500L)
        if (ForkCarPrompt.due(context)) step = ForkCarPrompt.savedStep().coerceIn(CarSteps.indices)
    }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && away) {
                away = false
                hints.stop()
                if (step in CarSteps.indices) step = (step + 1).coerceAtMost(CarSteps.lastIndex)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    // Una ventana cada vez: primero la de actualizar.
    if (step !in CarSteps.indices || app.naviamp.ui.ForkUpdate.dialogOpen || app.naviamp.ui.ForkUpdate.progress != null) return
    val current = CarSteps[step]
    val last = step == CarSteps.lastIndex
    val accent = app.naviamp.ui.ForkUi.accent
    fun close() {
        if (last) ForkCarPrompt.never() else ForkCarPrompt.later()
        step = -1
    }
    AlertDialog(
        // Tocar fuera no la cierra: es fácil hacerlo sin querer. Atrás es «Ahora no».
        properties = DialogProperties(dismissOnClickOutside = false),
        onDismissRequest = ::close,
        containerColor = Color(0xFF242424),
        titleContentColor = Color.White,
        textContentColor = Color(0xFFDDDDDD),
        title = { Text(current.title, fontSize = 24.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) { Text(current.text, fontSize = 18.sp, lineHeight = 25.sp) }
        },
        confirmButton = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(
                    onClick = {
                        when {
                            step == 0 -> step = 1
                            last -> close()
                            ForkCarPrompt.openSettings(context) -> {
                                away = true
                                // Si Android cierra Nazmo mientras tanto, al volver a abrirlo sigue por donde iba.
                                ForkCarPrompt.saveStep(step + 1)
                                hints.show(current.hint)
                            }
                            else -> Toast.makeText(context, "Busca «Android Auto» en los ajustes del móvil", Toast.LENGTH_LONG).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = if (accent.luminance() > 0.35f) Color.Black else Color.White),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                ) { Text(current.button, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
                if (step >= 2) CarTextButton("Repetir el paso anterior") { step -= 1 }
                if (!last) CarTextButton("Ahora no", ::close)
                if (step == 0) CarTextButton("No volver a preguntar") { ForkCarPrompt.never(); step = -1 }
            }
        },
    )
}

@Composable
internal fun CarTextButton(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(label, color = Color(0xFFBBBBBB), fontSize = 16.sp) }
}

/** Repite la orden encima de los ajustes de Android Auto un rato, para no tener que acordarse. */
private class ForkCarHints(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private var toast: Toast? = null

    fun show(text: String) {
        stop()
        repeat(5) { turn ->
            handler.postDelayed({
                toast = Toast.makeText(context, text, Toast.LENGTH_LONG).also { it.show() }
            }, 800L + turn * 4_000L)
        }
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        toast?.cancel()
        toast = null
    }
}
