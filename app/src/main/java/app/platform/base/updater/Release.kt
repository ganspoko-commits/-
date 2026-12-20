package app.platform.base.updater

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Строка таблицы public.releases. */
@Serializable
data class Release(
    val id: String,
    val channel: String,
    @SerialName("version_name") val versionName: String,
    @SerialName("version_code") val versionCode: Int,
    @SerialName("apk_path") val apkPath: String,
    val sha256: String,
    @SerialName("size_bytes") val sizeBytes: Long? = null,
    val changelog: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

object ReleaseParsing {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseList(body: String): List<Release> =
        json.decodeFromString(ListSerializer(Release.serializer()), body)
}

object VersionPolicy {
    /** Обновление предлагается только при строго большем versionCode: откат на меньший Android не ставит. */
    fun isNewer(currentVersionCode: Int, candidateVersionCode: Int): Boolean =
        candidateVersionCode > currentVersionCode

    fun latest(releases: List<Release>): Release? = releases.maxByOrNull { it.versionCode }
}

/** Первая непустая строка changelog (в нём сообщение коммита) для краткого показа. */
fun Release.changelogTitle(): String =
    changelog?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() } ?: "Без описания"
