package app.platform.base.core

import java.io.File
import java.security.MessageDigest

object Hashing {
    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().toHex()
    }

    /** Сравнение шестнадцатеричных хэшей без учёта регистра. Пустой ожидаемый хэш не подходит никогда. */
    fun matches(expected: String, actual: String): Boolean =
        expected.isNotBlank() && expected.trim().equals(actual.trim(), ignoreCase = true)

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
