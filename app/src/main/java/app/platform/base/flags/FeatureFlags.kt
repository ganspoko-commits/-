package app.platform.base.flags

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Строка таблицы public.feature_flags. channel = null означает «для всех каналов».
 * Управляет флагами админ через SQL, приложение их только читает.
 */
@Serializable
data class FlagRow(
    val key: String,
    val enabled: Boolean,
    val channel: String? = null,
)

object FeatureFlagRules {
    private val json = Json { ignoreUnknownKeys = true }

    /** Ключи включённых флагов, которые действуют на этом канале. Отсутствующий флаг считается выключенным. */
    fun enabledKeys(rows: List<FlagRow>, channel: String): Set<String> =
        rows.filter { it.enabled && (it.channel == null || it.channel == channel) }
            .map { it.key }
            .toSet()

    /** Ответ GET /rest/v1/feature_flags?select=key,enabled,channel. Лишние поля игнорируются. */
    fun parse(text: String): List<FlagRow> =
        json.decodeFromString(ListSerializer(FlagRow.serializer()), text)

    fun encodeCache(keys: Set<String>): String =
        json.encodeToString(ListSerializer(String.serializer()), keys.sorted())

    /** Повреждённый или пустой кэш даёт пустой набор: безопаснее выключить, чем включить по ошибке. */
    fun decodeCache(text: String?): Set<String> {
        if (text.isNullOrBlank()) return emptySet()
        return try {
            json.decodeFromString(ListSerializer(String.serializer()), text).toSet()
        } catch (e: Exception) {
            emptySet()
        }
    }
}

/** Где хранится кэш включённых флагов между запусками. Реализация на SharedPreferences: PrefsFlagsStore. */
interface FlagsStore {
    fun load(): String?
    fun save(text: String)
}

/**
 * Текущий набор включённых флагов для канала сборки.
 * Берётся из кэша при создании, обновляется ответом сервера через apply().
 */
class FeatureFlags(private val channel: String, private val store: FlagsStore) {
    private val state = MutableStateFlow(FeatureFlagRules.decodeCache(store.load()))

    /** Наблюдаемый набор включённых ключей (для интерфейса). */
    val enabled: StateFlow<Set<String>> = state.asStateFlow()

    fun isEnabled(key: String): Boolean = key in state.value

    /** Применяет ответ сервера. Возвращает true, если набор включённых флагов изменился. */
    fun apply(rows: List<FlagRow>): Boolean {
        val keys = FeatureFlagRules.enabledKeys(rows, channel)
        if (keys == state.value) return false
        store.save(FeatureFlagRules.encodeCache(keys))
        state.value = keys
        return true
    }
}
