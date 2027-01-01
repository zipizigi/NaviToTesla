package me.zipi.navitotesla.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import me.zipi.navitotesla.R

object RuntimePermissions {
    data class Prompt(
        val permissions: List<String>,
        @param:StringRes val rationale: Int,
        val denyKey: String,
    )

    val storagePermissions = listOf(Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE)

    private val storage = Prompt(storagePermissions, R.string.guideGrantStoragePermission, "denyFilePermission")

    private val notification =
        Prompt(
            listOf(Manifest.permission.POST_NOTIFICATIONS),
            R.string.guideGrantNotificationPermission,
            "denyNotificationPermission",
        )

    fun firstRunPrompt(sdkInt: Int = Build.VERSION.SDK_INT): Prompt = if (sdkInt >= Build.VERSION_CODES.TIRAMISU) notification else storage

    /**
     * 매니페스트에 없는 권한은 시스템 창 없이 바로 거부되므로 요청 대상에서 뺌.
     * 저장소 권한은 비스토어 빌드의 Android 9 이하에만 선언됨(maxSdkVersion 을 넘는 기기에서는 목록에서 빠짐).
     */
    fun missing(
        context: Context,
        permissions: List<String>,
    ): List<String> {
        val notGranted = permissions.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (notGranted.isEmpty()) return notGranted
        val declared = declaredPermissions(context)
        return notGranted.filter { it in declared }
    }

    @Volatile
    private var declaredCache: Set<String>? = null

    // 선언 목록은 프로세스가 사는 동안 바뀌지 않음.
    private fun declaredPermissions(context: Context): Set<String> =
        declaredCache ?: try {
            @Suppress("DEPRECATION")
            context.packageManager
                .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
                .requestedPermissions
                .orEmpty()
                .toSet()
                .also { declaredCache = it }
        } catch (_: PackageManager.NameNotFoundException) {
            emptySet()
        }

    @VisibleForTesting
    internal fun resetCacheForTest() {
        declaredCache = null
    }
}
