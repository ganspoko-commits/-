package app.platform.base.core

import android.content.Context
import app.platform.base.auth.AuthRepository
import app.platform.base.auth.SessionStore
import app.platform.base.updater.ApkDownloader
import app.platform.base.updater.ApkInstaller
import app.platform.base.updater.ApkVerifier
import app.platform.base.updater.ReleasesRepository
import app.platform.base.updater.UpdateManager
import app.platform.base.updater.UpdateNotifier
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Ручная сборка зависимостей: один контейнер на процесс, без DI-фреймворка.
 * Новые компоненты добавляются сюда; если их станет много, переход на Hilt делается отдельной задачей.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    val http = SupabaseHttp(httpClient)

    val auth = AuthRepository(http, SessionStore(appContext))

    val updateNotifier = UpdateNotifier(appContext)

    val updateManager = UpdateManager(
        auth = auth,
        releases = ReleasesRepository(http),
        downloader = ApkDownloader(appContext, http, auth),
        verifier = ApkVerifier(appContext),
        installer = ApkInstaller(appContext),
        notifier = updateNotifier,
        prefs = appContext.getSharedPreferences("updater", Context.MODE_PRIVATE),
    )
}
