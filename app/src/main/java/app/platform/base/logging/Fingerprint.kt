package app.platform.base.logging

import app.platform.base.core.Hashing

/**
 * Отпечаток ошибки для группировки в error_summary.
 * Берётся класс первопричины и первые 3 кадра стека из кода приложения (без номеров строк),
 * поэтому одна и та же ошибка из разных версий попадает в одну группу.
 */
object Fingerprint {
    private const val APP_PREFIX = "app.platform"
    private const val MAX_CAUSE_DEPTH = 10

    fun of(error: Throwable): String {
        var root = error
        var depth = 0
        while (root.cause != null && root.cause !== root && depth < MAX_CAUSE_DEPTH) {
            root = root.cause!!
            depth++
        }
        val frames = root.stackTrace.map { it.className + "." + it.methodName }
        return of(root.javaClass.name, frames)
    }

    fun of(exceptionClass: String, frames: List<String>): String {
        val appFrames = frames.filter { it.startsWith(APP_PREFIX) }
        val chosen = if (appFrames.isNotEmpty()) appFrames.take(3) else frames.take(3)
        val basis = exceptionClass + "|" + chosen.joinToString(">")
        return Hashing.sha256Hex(basis.toByteArray(Charsets.UTF_8)).take(16)
    }
}
