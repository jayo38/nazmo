package app.naviamp.domain.diagnostics

internal actual fun naviampStackFrames(throwable: Throwable): List<String> =
    throwable.stackTraceToString().lineSequence().drop(1).map(String::trim).filter(String::isNotEmpty).toList()
