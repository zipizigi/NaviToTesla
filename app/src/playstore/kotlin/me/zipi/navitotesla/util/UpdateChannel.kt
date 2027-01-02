package me.zipi.navitotesla.util

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.core.net.toUri
import me.zipi.navitotesla.model.Github.Release

object UpdateChannel {
    @Suppress("UNUSED_PARAMETER")
    fun startUpdate(
        activity: Activity,
        release: Release?,
    ) {
        val appId = activity.packageName.removeSuffix(".debug")
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, "market://details?id=$appId".toUri()))
        } catch (_: ActivityNotFoundException) {
            activity.startActivity(Intent(Intent.ACTION_VIEW, "https://play.google.com/store/apps/details?id=$appId".toUri()))
        }
    }

    @Composable
    fun DownloadDialog() = Unit

    @Suppress("UNUSED_PARAMETER")
    fun scheduleVersionCheck(context: Context) = Unit
}
