package app.platform.base.updater

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import app.platform.base.core.Hashing
import java.io.File

object SignerPolicy {
    /** Обновление допустимо, только если набор сертификатов подписи полностью совпадает с установленным. */
    fun sameSigners(installed: Set<String>, candidate: Set<String>): Boolean =
        installed.isNotEmpty() && installed == candidate
}

/**
 * Проверка перед установкой: SHA-256 из releases, пакет, versionCode и подпись.
 * Любое сомнение считается отказом.
 */
class ApkVerifier(private val context: Context) {

    sealed interface Result {
        data object Ok : Result
        data class Rejected(val reason: String) : Result
    }

    fun verify(file: File, release: Release): Result {
        if (!Hashing.matches(release.sha256, Hashing.sha256Hex(file))) {
            return Result.Rejected("Контрольная сумма не совпала: файл повреждён или подменён")
        }
        val pm = context.packageManager
        val archive = archiveInfo(pm, file)
            ?: return Result.Rejected("Файл не является корректным APK")
        if (archive.packageName != context.packageName) {
            return Result.Rejected("Файл относится к другому приложению")
        }
        if (versionCodeOf(archive) != release.versionCode.toLong()) {
            return Result.Rejected("Версия внутри файла не совпадает с заявленной")
        }
        val installed = try {
            readInstalledInfo(pm)
        } catch (e: PackageManager.NameNotFoundException) {
            return Result.Rejected("Не удалось прочитать подпись установленного приложения")
        }
        if (!SignerPolicy.sameSigners(signerDigests(installed), signerDigests(archive))) {
            return Result.Rejected("Подпись обновления не совпадает с подписью установленного приложения")
        }
        return Result.Ok
    }

    @Suppress("DEPRECATION")
    private fun archiveInfo(pm: PackageManager, file: File): PackageInfo? {
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        return pm.getPackageArchiveInfo(file.absolutePath, flags)
    }

    @Suppress("DEPRECATION")
    private fun readInstalledInfo(pm: PackageManager): PackageInfo {
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        return pm.getPackageInfo(context.packageName, flags)
    }

    @Suppress("DEPRECATION")
    private fun versionCodeOf(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()

    @Suppress("DEPRECATION")
    private fun signerDigests(info: PackageInfo): Set<String> {
        val signatures: Array<Signature>? = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.apkContentsSigners
        } else {
            info.signatures
        }
        return signatures?.map { Hashing.sha256Hex(it.toByteArray()) }?.toSet() ?: emptySet()
    }
}
