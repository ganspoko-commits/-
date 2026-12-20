package app.platform.base.updater

import android.content.Context
import android.net.Uri
import app.platform.base.auth.AuthRepository
import app.platform.base.core.Hashing
import app.platform.base.core.SupabaseHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Скачивает APK из закрытого бакета apk (нужен токен вошедшего пользователя) в кэш приложения.
 * Обрыв связи не теряет скачанное: следующая попытка продолжает с места обрыва (HTTP Range).
 */
class ApkDownloader(
    private val context: Context,
    private val http: SupabaseHttp,
    private val auth: AuthRepository,
) {
    private val dir: File
        get() = File(context.cacheDir, "updates").also { it.mkdirs() }

    fun targetFile(release: Release): File {
        // Имя файла строится из данных сервера: оставляем только буквы и цифры.
        val safe = release.sha256.filter { it.isLetterOrDigit() }.take(16)
        return File(dir, "${release.versionCode}-$safe.apk")
    }

    /**
     * Возвращает файл, чей SHA-256 совпал с releases.sha256.
     * IOException: нет связи (частичный файл остаётся для докачки); ApiException: ошибка сервера;
     * ChecksumException: файл повреждён или подменён (удаляется).
     */
    suspend fun download(release: Release, onProgress: (downloaded: Long, total: Long) -> Unit): File =
        withContext(Dispatchers.IO) {
            val target = targetFile(release)
            if (target.exists()) {
                if (Hashing.matches(release.sha256, Hashing.sha256Hex(target))) return@withContext target
                target.delete()
            }
            val part = File(target.path + ".part")
            val token = auth.validAccessToken() ?: throw ApiException(401)
            val offset = if (part.exists()) part.length() else 0L
            val path = Uri.encode(release.apkPath, "/")
            val builder = http.request("/storage/v1/object/authenticated/apk/$path", token).get()
            if (offset > 0) builder.header("Range", "bytes=$offset-")
            http.call(builder.build()) { response ->
                saveBody(response, part, offset, release.sizeBytes ?: -1L, onProgress)
            }
            if (!Hashing.matches(release.sha256, Hashing.sha256Hex(part))) {
                part.delete()
                throw ChecksumException()
            }
            if (!part.renameTo(target)) throw IOException("Не удалось сохранить файл обновления")
            target
        }

    /** Удаляет старые и недокачанные файлы, кроме файла релиза keep. */
    fun cleanup(keep: Release?) {
        val keepName = keep?.let { targetFile(it).name }
        dir.listFiles()?.forEach { file ->
            if (keepName == null || (file.name != keepName && file.name != "$keepName.part")) {
                file.delete()
            }
        }
    }

    private fun saveBody(
        response: Response,
        part: File,
        offset: Long,
        knownTotal: Long,
        onProgress: (Long, Long) -> Unit,
    ) {
        val append = when (response.code) {
            206 -> true
            200 -> false
            416 -> {
                part.delete()
                throw IOException("Докачка не удалась, повторите загрузку")
            }
            else -> throw ApiException(response.code)
        }
        val body = response.body ?: throw IOException("Пустой ответ сервера")
        val start = if (append) offset else 0L
        val total = when {
            knownTotal > 0 -> knownTotal
            body.contentLength() > 0 -> start + body.contentLength()
            else -> -1L
        }
        var written = start
        FileOutputStream(part, append).use { out ->
            body.byteStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    written += n
                    onProgress(written, total)
                }
            }
            out.fd.sync()
        }
    }
}
