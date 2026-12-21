package app.platform.base.logging

import android.content.SharedPreferences
import java.util.UUID

/**
 * Локальная настройка уровня детализации журнала. По умолчанию info.
 * Удалённое управление уровнем придёт вместе с feature flags (этап 5).
 */
class LogConfig(private val prefs: SharedPreferences) {

    var minLevel: LogLevel
        get() = LogLevel.fromWire(prefs.getString(KEY_LEVEL, null)) ?: LogLevel.INFO
        set(value) {
            prefs.edit().putString(KEY_LEVEL, value.wire).apply()
        }

    /** Подробные логи: уровень debug вместо info. */
    var verbose: Boolean
        get() = minLevel == LogLevel.DEBUG
        set(value) {
            minLevel = if (value) LogLevel.DEBUG else LogLevel.INFO
        }

    private companion object {
        const val KEY_LEVEL = "min_level"
    }
}

/** Случайный идентификатор установки. ANDROID_ID не используется: он привязывает событие к человеку сильнее, чем нужно. */
class DeviceIdentity(private val prefs: SharedPreferences) {

    fun id(): String {
        prefs.getString(KEY_DEVICE_ID, null)?.let { return it }
        val fresh = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, fresh).apply()
        return fresh
    }

    private companion object {
        const val KEY_DEVICE_ID = "device_id"
    }
}
