package me.zipi.navitotesla.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import me.zipi.navitotesla.R
import me.zipi.navitotesla.service.poifinder.KakaoPoiFinder
import me.zipi.navitotesla.service.poifinder.NaverPoiFinder
import me.zipi.navitotesla.service.poifinder.NaviDriveMode
import me.zipi.navitotesla.service.poifinder.PoiFinderFactory
import me.zipi.navitotesla.service.reader.KakaoDestinationReader
import me.zipi.navitotesla.service.reader.NaverDestinationReader
import me.zipi.navitotesla.util.AnalysisUtil
import me.zipi.navitotesla.util.AppUpdaterUtil
import me.zipi.navitotesla.util.PreferencesUtil

class NaviToTeslaAccessibilityService : AccessibilityService() {
    private val readers =
        mapOf(
            PoiFinderFactory.KAKAO_PACKAGE to KakaoDestinationReader(),
            PoiFinderFactory.NAVER_PACKAGE to NaverDestinationReader(),
        )

    override fun onServiceConnected() {
        super.onServiceConnected()
        connectedAt = System.currentTimeMillis()
        instance = this
        CoroutineScope(Dispatchers.IO).launch { loadConsent() }
        KakaoPoiFinder.setDriveModeProvider { driveMode(PoiFinderFactory.KAKAO_PACKAGE) }
        NaverPoiFinder.setDriveModeProvider { driveMode(PoiFinderFactory.NAVER_PACKAGE) }
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        detach()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        detach()
    }

    private fun detach() {
        connectedAt = 0L
        instance = null
        KakaoPoiFinder.setDriveModeProvider(null)
        NaverPoiFinder.setDriveModeProvider(null)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        try {
            // 미적재 상태면 적재만 걸고 이번 이벤트는 버린다.
            val consented = consentCache
            if (consented == null) {
                CoroutineScope(Dispatchers.IO).launch { loadConsent() }
                return
            }
            if (!consented) return

            val packageName = event.packageName?.toString() ?: return
            readers[packageName]?.onEvent(event) { rootInActiveWindow }
        } catch (e: Exception) {
            AnalysisUtil.warn("accessibility error: " + e.message)
            AnalysisUtil.recordException(e, "a11y: event type=${event.eventType} pkg=${event.packageName}")
        }
    }

    private fun driveMode(packageName: String): NaviDriveMode =
        readers[packageName]?.driveMode { rootInActiveWindow } ?: NaviDriveMode.UNKNOWN

    override fun onInterrupt() {}

    companion object {
        @Volatile private var connectedAt = 0L

        @Volatile private var instance: NaviToTeslaAccessibilityService? = null

        private const val KEY_CONSENT = "accessibilityConsent"
        private const val KEY_CONSENT_MIGRATED = "accessibilityConsentMigrated"

        /** onAccessibilityEvent 가 동기 콜백이라 저장소를 직접 못 읽는다. null = 미적재. */
        @Volatile private var consentCache: Boolean? = null

        private suspend fun loadConsent(): Boolean = PreferencesUtil.getBoolean(KEY_CONSENT, false).also { consentCache = it }

        suspend fun isConsented(): Boolean = consentCache ?: loadConsent()

        suspend fun setConsent(granted: Boolean) {
            PreferencesUtil.put(KEY_CONSENT, granted)
            consentCache = granted
        }

        suspend fun isActive(context: Context?): Boolean = isConsented() && isAccessibilityServiceEnabled(context)

        /**
         * 기존 사용자의 동의만 한 번 승계한다.
         * 최초 설치는 firstInstallTime == lastUpdateTime 이므로 대상이 되지 않는다.
         */
        suspend fun migrateConsentOnUpgrade(context: Context) {
            if (PreferencesUtil.getBoolean(KEY_CONSENT_MIGRATED, false)) return
            if (isUpgradedInstall(context) && isAccessibilityServiceEnabled(context)) {
                setConsent(true)
            }
            PreferencesUtil.put(KEY_CONSENT_MIGRATED, true)
        }

        private fun isUpgradedInstall(context: Context): Boolean =
            try {
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                info.lastUpdateTime > info.firstInstallTime
            } catch (e: Exception) {
                AnalysisUtil.recordException(e, "a11y: read install info")
                false
            }

        fun isAccessibilityServiceRunning(): Boolean = connectedAt > 0L

        fun closeScanWindow() {
            instance?.readers?.values?.forEach { it.closeScanWindow() }
        }

        private var lastNotifyAppVersion: String? = null

        /**
         * 내비게이션이 있고, 접근성이 필요하다면, 노티알림
         *
         * @param context     context
         * @param packageName packageName
         */
        fun notifyIfAvailable(
            context: Context,
            packageName: String,
            notificationText: String,
        ) {
            CoroutineScope(Dispatchers.Main).launch {
                if (!PoiFinderFactory.isAccessibilityRequired(packageName, notificationText)) {
                    return@launch
                }
                if (!isActive(context)) {
                    notifyRequireAccessibility(context)
                    return@launch
                }
                if (!isAccessibilityServiceRunning()) {
                    me.zipi.navitotesla.util.RelaunchNotifier.show(context)
                }
            }
        }

        private suspend fun notifyRequireAccessibility(context: Context) {
            val currentVersion = AppUpdaterUtil.getCurrentVersion(context)
            if (lastNotifyAppVersion == null) {
                lastNotifyAppVersion =
                    PreferencesUtil.getString("lastNotifyAppVersionForAccessibility")
            }
            if (lastNotifyAppVersion != null && lastNotifyAppVersion == currentVersion) {
                return
            }
            lastNotifyAppVersion = currentVersion
            PreferencesUtil.put("lastNotifyAppVersionForAccessibility", currentVersion)
            val notificationManager =
                context.getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val mChannel =
                    NotificationChannel(
                        "notification_channel",
                        "Notification",
                        NotificationManager.IMPORTANCE_LOW,
                    )
                notificationManager.createNotificationChannel(mChannel)
            }
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            intent!!.putExtra("noti_action", "requireAccessibility")
            val contentIntent =
                PendingIntent.getActivity(
                    context,
                    1,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            val notification =
                NotificationCompat
                    .Builder(context, "notification_channel")
                    .setContentIntent(contentIntent)
                    .setContentTitle(context.getString(R.string.requireAccessibility))
                    .setContentText(context.getString(R.string.guideRequireAccessibility))
                    .setSmallIcon(R.drawable.ic_baseline_accessibility_new_24)
                    .setOnlyAlertOnce(true)
                    .setAutoCancel(true)
                    .build()
            notificationManager.notify(2, notification)
        }

        fun isAccessibilityServiceEnabled(context: Context?): Boolean {
            if (context == null) {
                return false
            }
            val expected = "${context.packageName}/${NaviToTeslaAccessibilityService::class.java.name}"
            val enabled =
                android.provider.Settings.Secure.getString(
                    context.contentResolver,
                    android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                ) ?: return false
            return enabled.split(':').any { it == expected }
        }
    }
}
