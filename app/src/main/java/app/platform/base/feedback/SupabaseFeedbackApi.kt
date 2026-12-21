package app.platform.base.feedback

import app.platform.base.core.SupabaseHttp
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Обращения через Supabase: Storage (бакет screenshots) и PostgREST (таблица feedback).
 * Тело insert: ровно 6 колонок (см. FeedbackInsert), один объект, не массив.
 */
class SupabaseFeedbackApi(private val http: SupabaseHttp) : FeedbackApi {

    override suspend fun uploadScreenshot(path: String, jpeg: ByteArray, accessToken: String): ApiOutcome {
        val request = http.request("/storage/v1/object/screenshots/$path", accessToken)
            .header("x-upsert", "false")
            .post(jpeg.toRequestBody(JPEG))
            .build()
        return http.call(request) { response ->
            FeedbackHttpPolicy.classifyStorage(response.code, response.body?.string().orEmpty())
        }
    }

    override suspend fun insert(insert: FeedbackInsert, accessToken: String): ApiOutcome {
        val request = http.request("/rest/v1/feedback", accessToken)
            .header("Prefer", "return=minimal")
            .post(FeedbackJson.encodeInsert(insert).toRequestBody(JSON))
            .build()
        return http.call(request) { response -> FeedbackHttpPolicy.classify(response.code) }
    }

    override suspend fun list(userId: String, accessToken: String): ListOutcome {
        val query = "select=id,kind,body,created_at&user_id=eq.$userId&order=created_at.desc&limit=50"
        val request = http.request("/rest/v1/feedback?$query", accessToken).get().build()
        return http.call(request) { response ->
            if (response.isSuccessful) ListOutcome.Body(response.body?.string().orEmpty()) else ListOutcome.Failed(response.code)
        }
    }

    private companion object {
        val JSON = "application/json".toMediaType()
        val JPEG = "image/jpeg".toMediaType()
    }
}
