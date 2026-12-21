package app.platform.base.logging

import android.os.Build
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Что известно об устройстве. Ничего, что идентифицирует человека: только модель и версия Android. */
object DeviceInfo {
    fun collect(): JsonObject = buildJsonObject {
        put("manufacturer", Build.MANUFACTURER)
        put("model", Build.MODEL)
        put("sdk", Build.VERSION.SDK_INT)
        put("android", Build.VERSION.RELEASE)
    }
}
