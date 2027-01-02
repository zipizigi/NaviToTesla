package me.zipi.navitotesla.ui.setting

import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zipi.navitotesla.service.NaviToTeslaAccessibilityService
import me.zipi.navitotesla.util.AccessibilityDisclosure
import me.zipi.navitotesla.util.AnalysisUtil
import me.zipi.navitotesla.util.EnablerUtil
import me.zipi.navitotesla.util.PreferencesUtil

data class DiagnosticStatus(
    val notification: Boolean,
    val notificationListener: Boolean,
    val overlay: Boolean,
) {
    val anyFail: Boolean get() = !(notification && notificationListener && overlay)
}

sealed interface SettingDialog {
    data object AccessibilityHelp : SettingDialog

    /** 동의 창은 View 라 화면이 현재 Activity 로 띄움. */
    data object AccessibilityConsent : SettingDialog

    data object DisableAccessibility : SettingDialog

    data class RemoveCondition(
        val name: String,
    ) : SettingDialog

    data class AddBluetooth(
        val devices: List<String>,
    ) : SettingDialog

    data class BluetoothPermission(
        val permission: String,
    ) : SettingDialog

    data object OverlayPermission : SettingDialog

    data class DiagnosticGuide(
        @param:StringRes val title: Int,
        @param:StringRes val message: Int,
    ) : SettingDialog

    data object RequireLogViewer : SettingDialog
}

data class SettingUiState(
    val isAppEnabled: Boolean = true,
    val isConditionEnabled: Boolean = false,
    val bluetoothConditions: List<String> = emptyList(),
    /** null 은 아직 읽기 전이라 라디오를 둘 다 비워 둠. */
    val isAccessibilityActive: Boolean? = null,
    val showDuplicatePoiPopup: Boolean? = null,
    val isGuideDismissed: Boolean = false,
    val diagnostics: DiagnosticStatus? = null,
    /** 사용자가 점검 카드를 직접 접거나 펼친 값. null 이면 실패 항목 유무를 따름. */
    val diagnosticsUserExpanded: Boolean? = null,
    val logFileSize: Long = 0L,
    val dialog: SettingDialog? = null,
) {
    val isDiagnosticsExpanded: Boolean get() = diagnosticsUserExpanded ?: (diagnostics?.anyFail == true)
}

class SettingViewModel internal constructor(
    application: Application,
    private val ioDispatcher: CoroutineDispatcher,
    private val readDiagnostics: (Context) -> DiagnosticStatus,
) : AndroidViewModel(application) {
    constructor(application: Application) : this(application, Dispatchers.IO, ::diagnosticStatus)

    private val context: Context get() = getApplication()
    private val state = MutableStateFlow(SettingUiState())
    val uiState: StateFlow<SettingUiState> = state.asStateFlow()

    /** 화면이 다시 보일 때마다 호출. */
    fun refresh() {
        state.update { it.copy(isGuideDismissed = AccessibilityDisclosure.isGuideDismissedSync()) }
        loadStates()
        viewModelScope.launch {
            val active = NaviToTeslaAccessibilityService.isActive(context)
            setAccessibilityActive(active)
        }
        viewModelScope.launch {
            val showPopup = PreferencesUtil.getBoolean("duplicatePoiSelection", true)
            state.update { it.copy(showDuplicatePoiPopup = showPopup) }
        }
        viewModelScope.launch {
            val size = if (AnalysisUtil.isWritableLog) withContext(ioDispatcher) { AnalysisUtil.logFileSize } else 0L
            state.update { it.copy(logFileSize = size) }
        }
        refreshDiagnostics()
    }

    /**
     * 저장소의 현재 상태를 읽어 UI 상태에 반영한다.
     * 로드 경로는 절대 저장소에 다시 쓰지 않는다 — 그래야 화면 재진입이 사용자 설정을 덮어쓰지 않는다.
     */
    fun loadStates() {
        viewModelScope.launch {
            val appEnabled = EnablerUtil.getAppEnabled()
            val conditionEnabled = EnablerUtil.getConditionEnabled()
            val conditions = EnablerUtil.listBluetoothCondition()
            state.update {
                it.copy(isAppEnabled = appEnabled, isConditionEnabled = conditionEnabled, bluetoothConditions = conditions)
            }
        }
    }

    fun reloadBluetoothConditions() {
        viewModelScope.launch {
            val conditions = EnablerUtil.listBluetoothCondition()
            state.update { it.copy(bluetoothConditions = conditions) }
        }
    }

    /** 사용자가 실제로 토글을 바꿨을 때만 호출한다. 값이 바뀔 때만 저장한다. */
    fun setAppEnabledByUser(enabled: Boolean) {
        if (state.value.isAppEnabled == enabled) return
        state.update { it.copy(isAppEnabled = enabled) }
        viewModelScope.launch { EnablerUtil.setAppEnabled(enabled) }
    }

    /** 사용자가 실제로 토글을 바꿨을 때만 호출한다. 값이 바뀔 때만 저장한다. */
    fun setConditionEnabledByUser(enabled: Boolean) {
        if (state.value.isConditionEnabled == enabled) return
        state.update { it.copy(isConditionEnabled = enabled) }
        viewModelScope.launch { EnablerUtil.setConditionEnabled(enabled) }
    }

    fun addBluetoothCondition(name: String) {
        viewModelScope.launch {
            EnablerUtil.addBluetoothCondition(name).join()
            reloadBluetoothConditions()
        }
    }

    fun removeBluetoothCondition(name: String) {
        viewModelScope.launch {
            EnablerUtil.removeBluetoothCondition(name).join()
            reloadBluetoothConditions()
        }
    }

    fun setDuplicatePoiPopup(showPopup: Boolean) {
        state.update { it.copy(showDuplicatePoiPopup = showPopup) }
        viewModelScope.launch { PreferencesUtil.put("duplicatePoiSelection", showPopup) }
    }

    fun setAccessibilityActive(active: Boolean) {
        state.update { it.copy(isAccessibilityActive = active) }
    }

    fun enableAccessibility() {
        // 동의 전에는 켜진 것으로 보이지 않아야 한다.
        setAccessibilityActive(false)
        viewModelScope.launch {
            if (NaviToTeslaAccessibilityService.isActive(context)) {
                setAccessibilityActive(true)
            } else {
                showDialog(SettingDialog.AccessibilityConsent)
            }
        }
    }

    fun onAccessibilityConsentFinished(enabled: Boolean) {
        dismissDialog()
        setAccessibilityActive(enabled)
    }

    /** 동의를 회수하면 OS 접근성이 켜져 있어도 수집이 멈춘다. 서비스는 안드로이드 설정에서만 끌 수 있다. */
    fun revokeAccessibilityConsent() {
        setAccessibilityActive(false)
        viewModelScope.launch {
            if (!NaviToTeslaAccessibilityService.isConsented()) return@launch
            NaviToTeslaAccessibilityService.setConsent(false)
            if (NaviToTeslaAccessibilityService.isAccessibilityServiceEnabled(context)) {
                showDialog(SettingDialog.DisableAccessibility)
            }
        }
    }

    fun restoreGuide(onRestored: () -> Unit) {
        viewModelScope.launch {
            AccessibilityDisclosure.restoreGuide()
            onRestored()
            state.update { it.copy(isGuideDismissed = AccessibilityDisclosure.isGuideDismissedSync()) }
        }
    }

    fun refreshDiagnostics() {
        val status = readDiagnostics(context)
        state.update { it.copy(diagnostics = status) }
    }

    fun toggleDiagnostics() {
        state.update { it.copy(diagnosticsUserExpanded = !it.isDiagnosticsExpanded) }
    }

    fun resetDiagnosticsToggle() {
        state.update { it.copy(diagnosticsUserExpanded = null) }
    }

    fun showDialog(dialog: SettingDialog) {
        state.update { it.copy(dialog = dialog) }
    }

    fun dismissDialog() {
        state.update { it.copy(dialog = null) }
    }
}

private fun diagnosticStatus(context: Context) =
    DiagnosticStatus(
        notification = NotificationManagerCompat.from(context).areNotificationsEnabled(),
        notificationListener = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName),
        overlay = Settings.canDrawOverlays(context),
    )
