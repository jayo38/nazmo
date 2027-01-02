package app.naviamp.android

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import app.naviamp.domain.settings.ForkPrefs
import app.naviamp.domain.sonicautoplay.ForkTaste
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityRecognitionResult
import com.google.android.gms.location.DetectedActivity
import kotlinx.coroutines.delay

/**
 * Nazmo (v83): saber si se va en un vehículo por el movimiento del móvil («Actividad física»), sin GPS ni
 * ubicación. Solo mientras el servicio de música está en marcha. Sin permiso quedan Android Auto y el Bluetooth del coche.
 */
internal object ForkTravel {
    private const val Action = "app.naviamp.android.TRAVEL"
    private const val Key = "travel_prompt"
    private const val Yes = "si"
    private const val EveryMillis = 60_000L
    private var pending: PendingIntent? = null
    private var playing = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val now = intent?.let(ActivityRecognitionResult::extractResult)?.mostProbableActivity ?: return
            if (now.confidence < 60) return
            when (now.type) {
                DetectedActivity.IN_VEHICLE -> ForkTaste.carTravel = true
                DetectedActivity.ON_FOOT, DetectedActivity.WALKING, DetectedActivity.RUNNING, DetectedActivity.ON_BICYCLE -> ForkTaste.carTravel = false
                // Quieto puede ser un semáforo: se queda como estaba.
            }
        }
    }

    private fun supported(context: Context) =
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS

    /** Hasta Android 9 no hay permiso que pedir: vale con haber dicho que sí. */
    private fun allowed(context: Context) = if (Build.VERSION.SDK_INT < 29) ForkPrefs.read(Key) == Yes else
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    /** Se pregunta una sola vez, y nunca a la vez que la guía de Android Auto. */
    fun due(context: Context): Boolean =
        ForkPrefs.read(Key) == null && !ForkCarPrompt.due(context) && supported(context) && !allowed(context)

    fun answered(yes: Boolean) = ForkPrefs.write(Key, if (yes) Yes else "no")

    fun serviceStarted(context: Context) { playing = true; listen(context) }

    @SuppressLint("MissingPermission", "UnspecifiedImmutableFlag")
    fun listen(context: Context) {
        val app = context.applicationContext
        if (!playing || pending != null || !allowed(app) || !supported(app)) return
        runCatching {
            ContextCompat.registerReceiver(app, receiver, IntentFilter(Action), ContextCompat.RECEIVER_NOT_EXPORTED)
            // Los servicios de Google escriben el resultado dentro: tiene que poder cambiarse.
            val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val intent = PendingIntent.getBroadcast(app, 0, Intent(Action).setPackage(app.packageName), PendingIntent.FLAG_UPDATE_CURRENT or mutable)
            pending = intent
            // El estado de ahora y no solo los cambios: la música puede empezar con el viaje ya en marcha.
            ActivityRecognition.getClient(app).requestActivityUpdates(EveryMillis, intent)
        }
    }

    @SuppressLint("MissingPermission")
    fun serviceStopped(context: Context) {
        playing = false
        ForkTaste.carTravel = false
        val intent = pending ?: return
        pending = null
        val app = context.applicationContext
        runCatching { ActivityRecognition.getClient(app).removeActivityUpdates(intent) }
        runCatching { app.unregisterReceiver(receiver) }
    }
}

/** Explica para qué es antes de que Android pida el permiso, que solo dice «actividad física». */
@Composable
internal fun ForkTravelPromptHost(ready: Boolean) {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ForkTravel.listen(context) }
    LaunchedEffect(ready) {
        if (!ready || open) return@LaunchedEffect
        delay(2_000L)
        open = ForkTravel.due(context)
    }
    if (!open || app.naviamp.ui.ForkUpdate.dialogOpen || app.naviamp.ui.ForkUpdate.progress != null) return
    val accent = app.naviamp.ui.ForkUi.accent
    fun answer(yes: Boolean) {
        ForkTravel.answered(yes)
        open = false
        if (!yes) return
        if (Build.VERSION.SDK_INT >= 29) launcher.launch(Manifest.permission.ACTIVITY_RECOGNITION) else ForkTravel.listen(context)
    }
    AlertDialog(
        properties = DialogProperties(dismissOnClickOutside = false),
        onDismissRequest = { answer(false) },
        containerColor = Color(0xFF242424),
        titleContentColor = Color.White,
        textContentColor = Color(0xFFDDDDDD),
        title = { Text("¿Música para tus viajes?", fontSize = 24.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Nazmo puede notar que vas en coche por el movimiento del móvil y ponerte lo que sueles oír ahí. " +
                    "No usa el GPS ni sabe dónde estás. Android te pedirá el permiso de «Actividad física».", fontSize = 18.sp, lineHeight = 25.sp)
            }
        },
        confirmButton = {
            Column(Modifier.fillMaxWidth()) {
                Button(
                    onClick = { answer(true) },
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = if (accent.luminance() > 0.35f) Color.Black else Color.White),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                ) { Text("Sí", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
                CarTextButton("No, gracias") { answer(false) }
            }
        },
    )
}
