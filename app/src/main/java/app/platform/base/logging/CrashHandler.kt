package app.platform.base.logging

/**
 * Глобальный перехватчик необработанных исключений.
 * Пишет событие crash в очередь синхронно (оно уходит на сервер при следующем запуске)
 * и передаёт управление прежнему обработчику, чтобы система завершила процесс как обычно.
 */
class CrashHandler(
    private val logger: EventLogger,
    private val previous: Thread.UncaughtExceptionHandler?,
) : Thread.UncaughtExceptionHandler {

    override fun uncaughtException(thread: Thread, error: Throwable) {
        try {
            logger.crash(thread.name, error)
        } catch (ignored: Throwable) {
            // Сбой журнала не должен подменять исходный краш.
        }
        previous?.uncaughtException(thread, error)
    }

    companion object {
        fun install(logger: EventLogger) {
            Thread.setDefaultUncaughtExceptionHandler(
                CrashHandler(logger, Thread.getDefaultUncaughtExceptionHandler()),
            )
        }
    }
}
