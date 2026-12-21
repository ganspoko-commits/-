package app.platform.base.core

import android.content.Context
import android.util.Log
import app.platform.base.BuildConfig
import app.platform.base.auth.AuthRepository
import app.platform.base.auth.SessionStore
import app.platform.base.feedback.AttachmentHolder
import app.platform.base.feedback.FeedbackRepository
import app.platform.base.feedback.SupabaseFeedbackApi
import app.platform.base.flags.FeatureFlags
import app.platform.base.flags.FlagsRepository
import app.platform.base.flags.PrefsFlagsStore
import app.platform.base.flags.SupabaseFlagsApi
import app.platform.base.logging.DeviceIdentity
import app.platform.base.logging.DeviceInfo
import app.platform.base.logging.EventLogger
import app.platform.base.logging.EventStore
import app.platform.base.logging.EventUploader
import app.platform.base.logging.FileEventStore
import app.platform.base.logging.LogConfig
import app.platform.base.logging.SupabaseEventSender
import app.platform.base.updater.ApkDownloader
import app.platform.base.updater.ApkInstaller
import app.platform.base.updater.ApkVerifier
import app.platform.base.updater.ReleasesRepository
import app.platform.base.updater.UpdateManager
import app.platform.base.updater.UpdateNotifier
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Ручная сборка зависимостей: один контейнер на процесс, без DI-фреймворка.
 * Новые компоненты добавляются сюда; если их станет много, переход на Hilt делается отдельной задачей.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val loggingPrefs = appContext.getSharedPreferences("logging", Context.MODE_PRIVATE)
    val logConfig = LogConfig(loggingPrefs)
    val eventStore: EventStore = FileEventStore(File(appContext.filesDir, "events/queue.log"))
    val eventLogger = EventLogger(
        store = eventStore,
        deviceId = DeviceIdentity(loggingPrefs).id(),
        deviceInfo = DeviceInfo.collect(),
        appVersionCode = BuildConfig.VERSION_CODE,
        channel = BuildConfig.CHANNEL,
        minLevel = { logConfig.minLevel },
    )

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    val http = SupabaseHttp(httpClient)

    val auth = AuthRepository(http, SessionStore(appContext))

    /** Удалённое управление функциями: включённые флаги этого канала. Управляет админ через SQL. */
    val featureFlags = FeatureFlags(
        channel = BuildConfig.CHANNEL,
        store = PrefsFlagsStore(appContext.getSharedPreferences("flags", Context.MODE_PRIVATE)),
    )
    val balanceFeed = app.platform.base.flags.BalanceFeed(http, appContext.filesDir, BuildConfig.CHANNEL)
    val flagsRepository = FlagsRepository(
        api = SupabaseFlagsApi(http),
        flags = featureFlags,
        accessToken = { auth.validAccessToken() },
    )

    val eventUploader = EventUploader(
        store = eventStore,
        sender = SupabaseEventSender(http),
        accessToken = { auth.validAccessToken() },
        onRejected = { code, count ->
            // Только Logcat: запись в очередь событий здесь создала бы цикл отправки.
            Log.w("Platform", "Пачка из $count событий отклонена сервером (код $code) и отброшена")
        },
    )

    val feedbackRepository = FeedbackRepository(
        api = SupabaseFeedbackApi(http),
        userId = { auth.session.value?.userId },
        accessToken = { auth.validAccessToken() },
        // Перед отправкой обращения досылаем журнал, чтобы события сессии уже были на сервере.
        flushEvents = { eventUploader.flush() },
    )

    /** Снимок экрана переходит от кнопки «Сообщить» к форме обращения. */
    val attachmentHolder = AttachmentHolder()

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
