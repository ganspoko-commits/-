package app.platform.base

import android.app.Application
import app.platform.base.core.AppContainer
import app.platform.base.core.AppLog
import app.platform.base.logging.CrashHandler
import app.platform.base.logging.EventType
import app.platform.base.logging.EventUploadScheduler
import app.platform.base.logging.LogLevel
import app.platform.base.updater.UpdateScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class App : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Перехватчик крахов ставится первым, чтобы поймать сбои дальнейшего запуска.
        CrashHandler.install(container.eventLogger)
        AppLog.sink = container.eventLogger
        // error/fatal отправляются досрочно, не дожидаясь расписания.
        container.eventLogger.onUrgent = { EventUploadScheduler.uploadNow(this) }
        container.eventLogger.log(LogLevel.INFO, EventType.SYSTEM, "Запуск приложения")
        container.updateNotifier.createChannel()
        UpdateScheduler.schedule(this)
        EventUploadScheduler.schedule(this)
        // Краш прошлого запуска и накопленные события уходят при старте.
        EventUploadScheduler.uploadNow(this)
        // События, накопленные до входа, уходят сразу после входа.
        appScope.launch {
            container.auth.session
                .map { it?.userId }
                .distinctUntilChanged()
                .filterNotNull()
                .collect { EventUploadScheduler.uploadNow(this@App) }
        }
    }
}
