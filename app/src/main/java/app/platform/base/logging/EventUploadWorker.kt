package app.platform.base.logging

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.platform.base.App
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/** Фоновая отправка очереди событий. Пишет только в Logcat: запись в очередь здесь создала бы цикл. */
class EventUploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val uploader = (applicationContext as App).container.eventUploader
        return try {
            when (val result = uploader.flush()) {
                is FlushResult.Done -> {
                    if (result.sent > 0 || result.dropped > 0) {
                        Log.i(TAG, "События: отправлено ${result.sent}, отброшено ${result.dropped}")
                    }
                    Result.success()
                }
                FlushResult.NotSignedIn -> Result.success()
                is FlushResult.Retry -> Result.retry()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Отправка событий завершилась ошибкой", e)
            Result.failure()
        }
    }

    private companion object {
        const val TAG = "Platform"
    }
}

object EventUploadScheduler {
    private const val PERIODIC_NAME = "events-upload-periodic"
    private const val NOW_NAME = "events-upload-now"

    private fun constraints() =
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Раз в 15 минут (минимальный период WorkManager) при наличии сети. */
    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<EventUploadWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /**
     * Разовая отправка: при старте, после входа и после error/crash.
     * KEEP: если отправка уже идёт или ждёт сети, вторая не ставится (идущий flush заберёт и новые события).
     */
    fun uploadNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<EventUploadWorker>()
            .setConstraints(constraints())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(NOW_NAME, ExistingWorkPolicy.KEEP, request)
    }
}
