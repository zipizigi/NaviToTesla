package me.zipi.navitotesla.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.core.net.toUri
import me.zipi.navitotesla.BuildConfig
import me.zipi.navitotesla.background.VersionCheckWorker
import me.zipi.navitotesla.model.Github.Release

object UpdateChannel {
    fun startUpdate(
        activity: Activity,
        release: Release?,
    ) {
        val apkUrl = pickApkUrl(release)
        if (apkUrl != null) {
            ApkUpdater.start(activity.applicationContext, apkUrl)
        } else {
            activity.startActivity(Intent(Intent.ACTION_VIEW, AppUpdaterUtil.latestReleaseUrl().toUri()))
        }
    }

    @Composable
    fun DownloadDialog() = ApkDownloadDialog()

    fun scheduleVersionCheck(context: Context) = VersionCheckWorker.startVersionCheck(context)

    /** 릴리스에는 다른 flavor 의 apk 도 함께 올라가므로 이름에 flavor 가 들어간 것을 먼저 고름. */
    internal fun pickApkUrl(release: Release?): String? {
        val apks = release?.assets.orEmpty().filter { it.contentType == ApkUpdater.APK_MIME }
        val own = apks.firstOrNull { it.name?.contains(BuildConfig.BUILD_MODE) == true } ?: apks.firstOrNull()
        return own?.downloadUrl
    }
}
