package app.platform.base.core

import android.util.Log
import app.platform.base.logging.EventLogger
import app.platform.base.logging.EventType
import app.platform.base.logging.LogLevel
import kotlinx.serialization.json.JsonObject

/**
 * Единая точка логирования. Пишет в Logcat и дублирует в очередь событий (EventLogger),
 * откуда события уходят в Supabase. Вызывающий код менять не нужно.
 * Правило: в лог не попадают токены, пароли, коды приглашения и почта (Redactor вырезает их дополнительно).
 */
object AppLog {
    private const val TAG = "Platform"

    /** Куда дублируются события. Задаётся при старте приложения (App.onCreate). */
    @Volatile
    var sink: EventLogger? = null

    fun d(msg: String) {
        Log.d(TAG, msg)
        sink?.log(LogLevel.DEBUG, EventType.SYSTEM, msg)
    }

    fun i(msg: String) {
        Log.i(TAG, msg)
        sink?.log(LogLevel.INFO, EventType.SYSTEM, msg)
    }

    fun w(msg: String, t: Throwable? = null) {
        Log.w(TAG, msg, t)
        sink?.log(LogLevel.WARN, EventType.SYSTEM, msg, error = t)
    }

    fun e(msg: String, t: Throwable? = null) {
        Log.e(TAG, msg, t)
        sink?.log(LogLevel.ERROR, EventType.ERROR, msg, error = t)
    }

    /** Значимое действие пользователя (нажатие, переход, результат операции). */
    fun action(msg: String, data: JsonObject? = null) {
        Log.i(TAG, "action: $msg")
        sink?.log(LogLevel.INFO, EventType.ACTION, msg, data)
    }
}

fun nowSec(): Long = System.currentTimeMillis() / 1000
