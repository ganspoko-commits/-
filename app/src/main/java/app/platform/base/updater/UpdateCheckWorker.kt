package app.platform.base.updater

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.platform.base.App
import app.platform.base.core.AppLog
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/** Фоновая проверка обновлений: при новой версии показывает уведомление. */
class UpdateCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val manager = (applicationContext as App).container.updateManager
        return try {
            if (manager.checkInBackground()) Result.success() else Result.retry()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e("Фоновая проверка обновлений завершилась ошибкой", e)
            Result.failure()
        }
    }
}

object UpdateScheduler {
    private const val WORK_NAME = "update-check"

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(6, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
            )
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}
