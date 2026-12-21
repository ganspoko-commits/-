package app.platform.base.feedback

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import java.io.IOException

/** Итог одного сетевого вызова. 2xx и 409 («уже есть») считаются успехом: так повторная отправка не создаёт дублей. */
sealed interface ApiOutcome {
    data object Done : ApiOutcome
    data class Failed(val code: Int) : ApiOutcome
}

sealed interface ListOutcome {
    data class Body(val json: String) : ListOutcome
    data class Failed(val code: Int) : ListOutcome
}

/** Транспорт обращений. IOException означает «нет связи». Реализация: SupabaseFeedbackApi. */
interface FeedbackApi {
    suspend fun uploadScreenshot(path: String, jpeg: ByteArray, accessToken: String): ApiOutcome
    suspend fun insert(insert: FeedbackInsert, accessToken: String): ApiOutcome
    suspend fun list(userId: String, accessToken: String): ListOutcome
}

object FeedbackHttpPolicy {
    fun classify(code: Int): ApiOutcome = when (code) {
        in 200..299, 409 -> ApiOutcome.Done
        else -> ApiOutcome.Failed(code)
    }

    /** Storage при повторной загрузке того же пути отвечает 409 или 400 с текстом Duplicate: файл уже есть, это успех. */
    fun classifyStorage(code: Int, body: String): ApiOutcome =
        if (code == 400 && body.contains("Duplicate", ignoreCase = true)) ApiOutcome.Done else classify(code)
}

sealed interface SubmitResult {
    data object Sent : SubmitResult
    data object NotSignedIn : SubmitResult
    data object NoNetwork : SubmitResult

    /** stage: «скриншот» или «обращение»; code: HTTP-код ответа сервера. */
    data class Failed(val stage: String, val code: Int) : SubmitResult
}

sealed interface HistoryResult {
    data class Items(val items: List<FeedbackItem>) : HistoryResult
    data object NotSignedIn : HistoryResult
    data object NoNetwork : HistoryResult

    /** code = 0: сервер ответил, но ответ не удалось разобрать. */
    data class Failed(val code: Int) : HistoryResult
}

/**
 * Отправка обращений и история. Порядок отправки: досылка очереди событий (чтобы журнал сессии был на сервере),
 * загрузка скриншота, строка в feedback. Если скриншот не загрузился, строка не создаётся.
 * Пишет в журнал только вызывающий код (ViewModel): репозиторий остаётся чистым и тестируемым.
 */
class FeedbackRepository(
    private val api: FeedbackApi,
    private val userId: () -> String?,
    /** null: не вошёл. IOException: нет связи. */
    private val accessToken: suspend () -> String?,
    private val flushEvents: suspend () -> Unit,
) {

    suspend fun submit(draft: FeedbackDraft, screenshotJpeg: ByteArray?): SubmitResult {
        val token: String? = try {
            accessToken()
        } catch (e: IOException) {
            return SubmitResult.NoNetwork
        }
        val uid = userId()
        if (token == null || uid == null) return SubmitResult.NotSignedIn

        try {
            flushEvents()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Сбой досылки журнала не должен мешать отправить обращение.
        }

        val effective = draft.copy(hasScreenshot = screenshotJpeg != null)
        try {
            if (screenshotJpeg != null) {
                val upload = api.uploadScreenshot(FeedbackRules.screenshotPath(uid, effective.id), screenshotJpeg, token)
                if (upload is ApiOutcome.Failed) return SubmitResult.Failed(STAGE_SCREENSHOT, upload.code)
            }
            val insert = api.insert(FeedbackRules.toInsert(effective, uid), token)
            if (insert is ApiOutcome.Failed) return SubmitResult.Failed(STAGE_INSERT, insert.code)
            return SubmitResult.Sent
        } catch (e: IOException) {
            return SubmitResult.NoNetwork
        }
    }

    /** Свои обращения, новые сверху. Фильтр по user_id внутри api.list обязателен: админ по RLS видит все строки. */
    suspend fun history(): HistoryResult {
        val token: String? = try {
            accessToken()
        } catch (e: IOException) {
            return HistoryResult.NoNetwork
        }
        val uid = userId()
        if (token == null || uid == null) return HistoryResult.NotSignedIn
        return try {
            when (val outcome = api.list(uid, token)) {
                is ListOutcome.Failed -> HistoryResult.Failed(outcome.code)
                is ListOutcome.Body -> try {
                    HistoryResult.Items(FeedbackJson.parseList(outcome.json))
                } catch (e: SerializationException) {
                    HistoryResult.Failed(0)
                }
            }
        } catch (e: IOException) {
            HistoryResult.NoNetwork
        }
    }

    companion object {
        const val STAGE_SCREENSHOT = "скриншот"
        const val STAGE_INSERT = "обращение"
    }
}
