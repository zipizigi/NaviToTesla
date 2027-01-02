package me.zipi.navitotesla.background

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.WorkerParameters
import me.zipi.navitotesla.BuildConfig
import me.zipi.navitotesla.R
import me.zipi.navitotesla.util.AnalysisUtil
import me.zipi.navitotesla.util.AppUpdaterUtil
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class VersionCheckWorker(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {
    override suspend fun doWork(): Result {
        AnalysisUtil.log("Start version check worker")
        notifyIfUpdateAvailable(applicationContext)
        return Result.success()
    }

    companion object {
        private const val CHANNEL_ID = "update_notification_channel"
        private var lastCheck = 0L

        fun startVersionCheck(context: Context) {
            AnalysisUtil.log("Register version check worker")
            val workRequest: WorkRequest =
                OneTimeWorkRequestBuilder<VersionCheckWorker>()
                    .setConstraints(
                        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
                    ).setInitialDelay(1, TimeUnit.MINUTES)
                    .build()
            WorkManager.getInstance(context).enqueue(workRequest)
        }

        private suspend fun notifyIfUpdateAvailable(context: Context) {
            if (BuildConfig.DEBUG) {
                return
            }
            if (abs(System.currentTimeMillis() - lastCheck) < 5 * 60 * 1000 || AppUpdaterUtil.isDoNotShow()) {
                return
            }
            lastCheck = System.currentTimeMillis()
            if (!AppUpdaterUtil.isUpdateAvailable(context)) {
                return
            }
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                notificationManager.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Update notification", NotificationManager.IMPORTANCE_LOW),
                )
            }
            val contentIntent =
                PendingIntent.getActivity(
                    context,
                    0,
                    context.packageManager.getLaunchIntentForPackage(context.packageName),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            val notification =
                NotificationCompat
                    .Builder(context, CHANNEL_ID)
                    .setContentIntent(contentIntent)
                    .setContentTitle(context.getString(R.string.updateAvailable))
                    .setContentText(context.getString(R.string.guideUpdateAvailable))
                    .setSmallIcon(R.drawable.ic_baseline_system_update_24)
                    .setOnlyAlertOnce(true)
                    .setAutoCancel(true)
                    .build()
            notificationManager.notify(0, notification)
        }
    }
}
