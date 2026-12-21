package app.platform.base.flags

import kotlinx.serialization.SerializationException
import java.io.IOException

sealed interface FlagsFetch {
    data class Body(val json: String) : FlagsFetch
    data class Failed(val code: Int) : FlagsFetch
}

/** Транспорт флагов. IOException означает «нет связи». Реализация: SupabaseFlagsApi. */
interface FlagsApi {
    suspend fun fetch(accessToken: String): FlagsFetch
}

sealed interface RefreshResult {
    /** changed = true, если набор включённых флагов изменился. */
    data class Updated(val changed: Boolean) : RefreshResult
    data object NotSignedIn : RefreshResult
    data object NoNetwork : RefreshResult

    /** code = 0: сервер ответил, но ответ не удалось разобрать. Кэш при любой ошибке остаётся прежним. */
    data class Failed(val code: Int) : RefreshResult
}

/**
 * Обновляет флаги с сервера. Любая ошибка оставляет прежний кэш: флаги не должны пропадать из-за плохой сети.
 * Журнал пишет вызывающий код, репозиторий остаётся чистым.
 */
class FlagsRepository(
    private val api: FlagsApi,
    private val flags: FeatureFlags,
    /** null: не вошёл. IOException: нет связи. */
    private val accessToken: suspend () -> String?,
) {
    suspend fun refresh(): RefreshResult {
        val token: String? = try {
            accessToken()
        } catch (e: IOException) {
            return RefreshResult.NoNetwork
        }
        if (token == null) return RefreshResult.NotSignedIn
        return try {
            when (val fetched = api.fetch(token)) {
                is FlagsFetch.Failed -> RefreshResult.Failed(fetched.code)
                is FlagsFetch.Body -> try {
                    RefreshResult.Updated(flags.apply(FeatureFlagRules.parse(fetched.json)))
                } catch (e: SerializationException) {
                    RefreshResult.Failed(0)
                }
            }
        } catch (e: IOException) {
            RefreshResult.NoNetwork
        }
    }
}
