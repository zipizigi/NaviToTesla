package me.zipi.navitotesla.ui.home

import android.content.Context
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.zipi.navitotesla.background.TokenWorker
import me.zipi.navitotesla.model.SendMode
import me.zipi.navitotesla.model.Token
import me.zipi.navitotesla.model.Vehicle
import me.zipi.navitotesla.service.NaviToTeslaService
import me.zipi.navitotesla.util.AccessibilityDisclosure
import me.zipi.navitotesla.util.AppUpdaterUtil
import me.zipi.navitotesla.util.PreferencesUtil
import me.zipi.navitotesla.util.RuntimePermissions
import me.zipi.navitotesla.util.TeslaAppDetector

/** 홈 화면이 의존하는 저장소·권한 상태·외부 호출. */
interface HomeEnvironment {
    fun now(): Long

    suspend fun isPrefsAvailable(): Boolean

    fun shareModeSync(): String?

    suspend fun savedShareMode(): String?

    suspend fun saveShareMode(mode: String)

    suspend fun defaultSendMode(): SendMode

    suspend fun fallbackSendMode(): SendMode

    suspend fun saveDefaultSendMode(mode: SendMode)

    suspend fun saveFallbackSendMode(mode: SendMode)

    suspend fun loadToken(): Token?

    /** 다른 사용자 설정(shareMode 등)은 두고 토큰·차량 키만 지움. */
    suspend fun removeTokenAndVehicle()

    suspend fun refreshToken(refreshToken: String): Token?

    suspend fun getVehicles(token: Token?): List<Vehicle>

    suspend fun loadVehicleId(): Long

    suspend fun saveVehicleId(id: Long)

    suspend fun startTokenWorker()

    fun cancelTokenWorker()

    fun runtimePermissionPrompt(): RuntimePermissions.Prompt?

    fun missingPermissions(permissions: List<String>): List<String>

    suspend fun isPermissionDenied(denyKey: String): Boolean

    suspend fun recordPermissionDenied(denyKey: String)

    suspend fun isNotificationListenerEnabled(): Boolean

    fun canDrawOverlays(): Boolean

    fun isTeslaAppInstalled(): Boolean

    fun isAccessibilityDialogShowing(): Boolean

    suspend fun isAccessibilityActive(): Boolean

    suspend fun shouldAutoShowAccessibility(): Boolean

    suspend fun markAccessibilityShown()

    fun isAccessibilityGuideDismissed(): Boolean

    suspend fun dismissAccessibilityGuide()

    fun currentVersion(): String

    suspend fun isUpdateAvailable(): Boolean
}

internal class AndroidHomeEnvironment(
    private val context: Context,
) : HomeEnvironment {
    private val service by lazy { NaviToTeslaService(context) }

    override fun now(): Long = System.currentTimeMillis()

    override suspend fun isPrefsAvailable(): Boolean = PreferencesUtil.isAvailable()

    override fun shareModeSync(): String? = PreferencesUtil.getStringSync("shareMode", null)

    override suspend fun savedShareMode(): String? = PreferencesUtil.getString("shareMode", null)

    override suspend fun saveShareMode(mode: String) {
        PreferencesUtil.put("shareMode", mode)
    }

    override suspend fun defaultSendMode(): SendMode = PreferencesUtil.getDefaultSendMode()

    override suspend fun fallbackSendMode(): SendMode = PreferencesUtil.getFallbackSendMode()

    override suspend fun saveDefaultSendMode(mode: SendMode) = PreferencesUtil.setDefaultSendMode(mode)

    override suspend fun saveFallbackSendMode(mode: SendMode) = PreferencesUtil.setFallbackSendMode(mode)

    override suspend fun loadToken(): Token? = PreferencesUtil.loadToken()

    override suspend fun removeTokenAndVehicle() {
        PreferencesUtil.remove("refreshToken")
        PreferencesUtil.remove("accessToken")
        PreferencesUtil.remove("tokenUpdated")
        PreferencesUtil.remove("vehicleId")
    }

    override suspend fun refreshToken(refreshToken: String): Token? = withContext(Dispatchers.IO) { service.refreshToken(refreshToken) }

    override suspend fun getVehicles(token: Token?): List<Vehicle> = withContext(Dispatchers.IO) { service.getVehicles(token) }

    override suspend fun loadVehicleId(): Long = service.loadVehicleId()

    override suspend fun saveVehicleId(id: Long) = service.saveVehicleId(id)

    override suspend fun startTokenWorker() = TokenWorker.startBackgroundWork(context)

    override fun cancelTokenWorker() = TokenWorker.cancelBackgroundWork(context)

    override fun runtimePermissionPrompt(): RuntimePermissions.Prompt? = RuntimePermissions.firstRunPrompt()

    override fun missingPermissions(permissions: List<String>): List<String> = RuntimePermissions.missing(context, permissions)

    override suspend fun isPermissionDenied(denyKey: String): Boolean = PreferencesUtil.getBoolean(denyKey, false)

    override suspend fun recordPermissionDenied(denyKey: String) {
        PreferencesUtil.put(denyKey, true)
    }

    override suspend fun isNotificationListenerEnabled(): Boolean =
        withContext(Dispatchers.IO) {
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        }

    override fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    override fun isTeslaAppInstalled(): Boolean = TeslaAppDetector.isInstalled()

    override fun isAccessibilityDialogShowing(): Boolean = AccessibilityDisclosure.isShowing()

    override suspend fun isAccessibilityActive(): Boolean = AccessibilityDisclosure.isActiveAsync(context)

    override suspend fun shouldAutoShowAccessibility(): Boolean = AccessibilityDisclosure.shouldAutoShow(context)

    override suspend fun markAccessibilityShown() = AccessibilityDisclosure.markAutoShown()

    override fun isAccessibilityGuideDismissed(): Boolean = AccessibilityDisclosure.isGuideDismissedSync()

    override suspend fun dismissAccessibilityGuide() = AccessibilityDisclosure.dismissGuide()

    override fun currentVersion(): String = AppUpdaterUtil.getCurrentVersion(context)

    override suspend fun isUpdateAvailable(): Boolean = AppUpdaterUtil.isUpdateAvailable(context)
}
