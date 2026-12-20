package app.platform.base.core

import android.util.Log

/**
 * Единая точка логирования. Этап 3 заменит реализацию на очередь событий с отправкой в Supabase,
 * вызывающий код менять не придётся.
 * Правило: в лог не попадают токены, пароли, коды приглашения и почта.
 */
object AppLog {
    private const val TAG = "Platform"

    fun d(msg: String) {
        Log.d(TAG, msg)
    }

    fun i(msg: String) {
        Log.i(TAG, msg)
    }

    fun w(msg: String, t: Throwable? = null) {
        Log.w(TAG, msg, t)
    }

    fun e(msg: String, t: Throwable? = null) {
        Log.e(TAG, msg, t)
    }
}

fun nowSec(): Long = System.currentTimeMillis() / 1000
