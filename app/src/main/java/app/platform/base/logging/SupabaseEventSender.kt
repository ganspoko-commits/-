package app.platform.base.logging

import app.platform.base.core.SupabaseHttp
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** Отправка пачки в public.events («-свалка») через PostgREST. user_id и created_at сервер ставит сам. */
class SupabaseEventSender(private val http: SupabaseHttp) : EventSender {

    override suspend fun send(events: List<AppEvent>, accessToken: String): SendOutcome {
        val body = EventBatchJson.encode(events).toRequestBody(JSON)
        val request = http.request("/rest/v1/events", accessToken)
            .header("Prefer", "return=minimal")
            .post(body)
            .build()
        return try {
            http.call(request) { response -> UploadPolicy.classify(response.code) }
        } catch (e: IOException) {
            SendOutcome.Retry("нет связи")
        }
    }

    private companion object {
        val JSON = "application/json".toMediaType()
    }
}
