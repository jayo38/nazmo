package app.naviamp.domain.concurrency

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlin.coroutines.CoroutineContext

/** Trabajadores para lecturas que bloquean. En la web hay un solo hilo. */
expect val forkBlockingDispatcher: CoroutineDispatcher

/** Solo lo usa el motor nativo (BASS); la web no lo tiene y nunca llega aquí. */
internal expect fun <T> forkRunBlocking(context: CoroutineContext, block: suspend CoroutineScope.() -> T): T
