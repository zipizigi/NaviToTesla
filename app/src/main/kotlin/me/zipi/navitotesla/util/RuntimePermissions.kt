package me.zipi.navitotesla.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import me.zipi.navitotesla.R

object RuntimePermissions {
    data class Prompt(
        val permissions: List<String>,
        @param:StringRes val rationale: Int,
        val denyKey: String,
    )

    private val notification =
        Prompt(
            listOf(Manifest.permission.POST_NOTIFICATIONS),
            R.string.guideGrantNotificationPermission,
            "denyNotificationPermission",
        )

    /** Android 12 이하에는 실행 중에 물어야 하는 권한이 없음. */
    fun firstRunPrompt(sdkInt: Int = Build.VERSION.SDK_INT): Prompt? = if (sdkInt >= Build.VERSION_CODES.TIRAMISU) notification else null

    fun missing(
        context: Context,
        permissions: List<String>,
    ): List<String> = permissions.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
}
