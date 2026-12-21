package app.platform.base.flags

import app.platform.base.core.SupabaseHttp

/** Чтение public.feature_flags через PostgREST. Запись клиенту недоступна (только админ через SQL). */
class SupabaseFlagsApi(private val http: SupabaseHttp) : FlagsApi {

    override suspend fun fetch(accessToken: String): FlagsFetch {
        val request = http.request("/rest/v1/feature_flags?select=key,enabled,channel", accessToken)
            .get()
            .build()
        return http.call(request) { response ->
            if (response.isSuccessful) FlagsFetch.Body(response.body?.string().orEmpty()) else FlagsFetch.Failed(response.code)
        }
    }
}
