package app.platform.base.updater

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import app.platform.base.App
import app.platform.base.core.AppLog

/** Получает результат установки от PackageInstaller. */
class InstallResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val details = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Система просит подтверждение: показываем её окно установки.
                val confirm = confirmIntent(intent)
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(confirm)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> AppLog.i("Обновление установлено")
            else -> {
                AppLog.w("Установка не удалась: код $status, $details")
                val app = context.applicationContext as App
                app.container.updateManager.onInstallFailed(statusMessage(status))
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun confirmIntent(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        }

    private fun statusMessage(status: Int): String = when (status) {
        PackageInstaller.STATUS_FAILURE_ABORTED -> "Установка отменена"
        PackageInstaller.STATUS_FAILURE_BLOCKED -> "Установка заблокирована системой"
        PackageInstaller.STATUS_FAILURE_CONFLICT -> "Конфликт версий или подписи, обновление не установлено"
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "Обновление несовместимо с этим устройством"
        PackageInstaller.STATUS_FAILURE_INVALID -> "Установщик отклонил файл обновления"
        PackageInstaller.STATUS_FAILURE_STORAGE -> "Недостаточно места для установки"
        else -> "Не удалось установить обновление"
    }

    companion object {
        const val ACTION = "app.platform.base.INSTALL_RESULT"
    }
}
