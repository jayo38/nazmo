package app.naviamp.domain.concurrency

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.coroutines.CoroutineContext

actual val forkBlockingDispatcher: CoroutineDispatcher = Dispatchers.Default

internal actual fun <T> forkRunBlocking(context: CoroutineContext, block: suspend CoroutineScope.() -> T): T =
    error("La web no puede bloquear su hilo")
