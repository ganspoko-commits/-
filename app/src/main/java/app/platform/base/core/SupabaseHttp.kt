package app.platform.base.core

import app.platform.base.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Единый сетевой слой для Supabase (Auth, REST, Storage).
 * Всегда шлёт publishable-ключ; токен пользователя добавляется, если передан.
 */
class SupabaseHttp(val client: OkHttpClient) {
    private val baseUrl = BuildConfig.SUPABASE_URL
    private val apiKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY

    fun request(path: String, accessToken: String? = null): Request.Builder {
        val builder = Request.Builder().url(baseUrl + path).header("apikey", apiKey)
        if (accessToken != null) builder.header("Authorization", "Bearer $accessToken")
        return builder
    }

    /** Выполняет запрос вне главного потока и гарантированно закрывает ответ. */
    suspend fun <T> call(request: Request, block: (Response) -> T): T =
        withContext(Dispatchers.IO) {
            client.newCall(request).execute().use(block)
        }
}
