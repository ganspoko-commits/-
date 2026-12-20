package app.platform.base.updater

import app.platform.base.core.SupabaseHttp

/** Чтение опубликованных сборок из public.releases (доступно только вошедшим пользователям, RLS). */
class ReleasesRepository(private val http: SupabaseHttp) {

    /** Последние релизы канала, новые первыми. IOException: нет связи; ApiException: ответ сервера с ошибкой. */
    suspend fun fetch(channel: String, accessToken: String, limit: Int = 20): List<Release> {
        val path = "/rest/v1/releases" +
            "?select=id,channel,version_name,version_code,apk_path,sha256,size_bytes,changelog,created_at" +
            "&channel=eq.$channel&order=version_code.desc&limit=$limit"
        val request = http.request(path, accessToken).get().build()
        return http.call(request) { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw ApiException(response.code)
            ReleaseParsing.parseList(text)
        }
    }
}
