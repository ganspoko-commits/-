package app.platform.base.updater

/** Сервер ответил ошибкой (не сетевой сбой): код HTTP в code. */
class ApiException(val code: Int) : Exception("Supabase API: код $code")

/** Скачанный файл не совпал с SHA-256 из releases. */
class ChecksumException : Exception("Контрольная сумма скачанного файла не совпала")
