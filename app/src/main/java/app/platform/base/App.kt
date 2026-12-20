package app.platform.base

import android.app.Application
import app.platform.base.core.AppContainer
import app.platform.base.updater.UpdateScheduler

class App : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.updateNotifier.createChannel()
        UpdateScheduler.schedule(this)
    }
}
