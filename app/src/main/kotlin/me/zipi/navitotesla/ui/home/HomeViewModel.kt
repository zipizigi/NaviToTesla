package me.zipi.navitotesla.ui.home

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.zipi.navitotesla.model.SendMode
import me.zipi.navitotesla.model.Token
import me.zipi.navitotesla.model.Vehicle
import me.zipi.navitotesla.util.AnalysisUtil

data class HomeUiState(
    /** 저장 전이면 null. */
    val shareMode: String? = null,
    val isTeslaAppInstalled: Boolean = false,
    val accessToken: String = "",
    val hasToken: Boolean = false,
    val isCheckingToken: Boolean = false,
    val vehicles: List<Vehicle> = emptyList(),
    val selectedVehicleId: Long? = null,
    val defaultSendMode: SendMode? = null,
    val fallbackSendMode: SendMode? = null,
    val appVersion: String = "1.0",
    val isUpdateAvailable: Boolean = false,
    val showAccessibilityCard: Boolean = false,
) {
    val useApi: Boolean get() = shareMode != SHARE_MODE_APP
    val showApiCards: Boolean get() = shareMode == SHARE_MODE_API
}

/** 홈 화면에 한 번에 하나만 뜨는 안내 창. */
sealed interface Prompt {
    data class RuntimePermission(
        @param:StringRes val rationale: Int,
        val permissions: List<String>,
    ) : Prompt

    data object PermissionDenied : Prompt

    data object NotificationListener : Prompt

    data object Overlay : Prompt

    data object AccessibilityTeaser : Prompt

    data object AccessibilityConsent : Prompt

    data object ClearToken : Prompt
}

const val SHARE_MODE_APP = "app"
const val SHARE_MODE_API = "api"

private const val VEHICLE_REFRESH_COOLDOWN_MS = 10 * 60 * 1000L

class HomeViewModel internal constructor(
    application: Application,
    private val env: HomeEnvironment,
) : AndroidViewModel(application) {
    constructor(application: Application) : this(application, AndroidHomeEnvironment(application))

    // 첫 프레임에서 토큰·차량 카드가 깜빡이지 않게 동기로 읽음.
    private val _uiState = MutableStateFlow(HomeUiState(shareMode = env.shareModeSync()))
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _currentPrompt = MutableStateFlow<Prompt?>(null)
    val currentPrompt: StateFlow<Prompt?> = _currentPrompt.asStateFlow()

    // 빠른 입력·한글 조합 중 커서가 튀지 않도록 입력값은 StateFlow 대신 TextFieldState 로 보관
    val refreshTokenInput = TextFieldState()

    private val updateCheck = Channel<Unit>(Channel.CONFLATED)

    /** 안내가 모두 끝난 뒤의 업데이트 확인 요청. */
    val updateCheckRequests: Flow<Unit> = updateCheck.receiveAsFlow()

    /** 알림을 눌러 들어온 접근성 동의 요청. 다른 안내보다 먼저 처리함. */
    var accessibilityPromptRequested = false
        private set

    private var isStarted = false
    private var isResumed = false
    private var runtimePermissionInFlight = false
    private val promptMutex = Mutex()

    private var token: Token? = null
    private var tokenRendered = false
    private var refreshToken = ""
    private var lastFetchedToken = ""
    private var lastTokenFetchTime = 0L

    fun requestAccessibilityPrompt() {
        accessibilityPromptRequested = true
    }

    /** 화면이 새로 만들어질 때. */
    fun onViewCreated() {
        if (tokenRendered) {
            refreshTokenInput.setTextAndPlaceCursorAtEnd(token?.refreshToken.orEmpty())
            _uiState.update { it.copy(accessToken = token?.accessToken.orEmpty()) }
        }
        viewModelScope.launch {
            val default = env.defaultSendMode()
            val fallback = env.fallbackSendMode()
            _uiState.update { it.copy(defaultSendMode = default, fallbackSendMode = fallback) }
        }
        viewModelScope.launch { selectSavedVehicle(_uiState.value.vehicles) }
        fetchTokenAndVehicles(refreshToken)
    }

    fun onStart() {
        isStarted = true
    }

    fun onStop() {
        isStarted = false
    }

    fun onResume() {
        isResumed = true
        viewModelScope.launch { if (env.isPrefsAvailable()) bindAccessibilityGuide() }
        advancePrompts()
        viewModelScope.launch { _uiState.update { it.copy(appVersion = env.currentVersion()) } }
        viewModelScope.launch { applyToken(env.loadToken()) }
        viewModelScope.launch {
            val available = env.isUpdateAvailable()
            _uiState.update { it.copy(isUpdateAvailable = available) }
        }
        viewModelScope.launch { updateShareMode() }
        viewModelScope.launch { _uiState.update { it.copy(isTeslaAppInstalled = env.isTeslaAppInstalled()) } }
    }

    fun onPause() {
        isResumed = false
    }

    private fun advancePrompts() {
        viewModelScope.launch { promptMutex.withLock { showNextPrompt() } }
    }

    private suspend fun showNextPrompt() {
        // 저장소를 못 읽으면 기본값으로 권한·안내 창이 떠서 MainActivity 의 초기화 안내를 가림.
        if (!env.isPrefsAvailable()) return
        if (!canShowPrompt()) return
        if (accessibilityPromptRequested && promptAccessibility()) return
        if (promptRuntimePermission()) return
        if (promptNotificationListener()) return
        if (resolveShareMode() == SHARE_MODE_APP && promptOverlayPermission()) return
        if (promptAccessibility()) return
        // 릴리스 조회가 끝날 때까지 다음 안내가 밀리지 않게 화면에서 따로 실행함.
        updateCheck.trySend(Unit)
    }

    private fun canShowPrompt(): Boolean =
        isResumed &&
            !runtimePermissionInFlight &&
            _currentPrompt.value == null &&
            !env.isAccessibilityDialogShowing()

    /** 다음 안내로 넘어가지 말아야 하면 true. */
    private fun show(prompt: Prompt): Boolean {
        if (canShowPrompt()) _currentPrompt.value = prompt
        return true
    }

    private suspend fun promptRuntimePermission(): Boolean {
        val prompt = env.runtimePermissionPrompt() ?: return false
        val missing = env.missingPermissions(prompt.permissions)
        if (missing.isEmpty() || env.isPermissionDenied(prompt.denyKey)) return false
        return show(Prompt.RuntimePermission(prompt.rationale, missing))
    }

    private suspend fun promptNotificationListener(): Boolean {
        if (env.isNotificationListenerEnabled()) return false
        return show(Prompt.NotificationListener)
    }

    private fun promptOverlayPermission(): Boolean {
        if (env.canDrawOverlays()) return false
        return show(Prompt.Overlay)
    }

    /** 알림 경로는 전문으로 직행하고, 그 외에는 버전당 한 번 1단계 안내를 띄움. */
    private suspend fun promptAccessibility(): Boolean {
        if (env.isAccessibilityActive()) {
            accessibilityPromptRequested = false
            return false
        }
        val fromNotification = accessibilityPromptRequested
        if (!fromNotification && !env.shouldAutoShowAccessibility()) return false
        if (!canShowPrompt()) return true
        if (fromNotification) {
            accessibilityPromptRequested = false
            _currentPrompt.value = Prompt.AccessibilityConsent
        } else {
            _currentPrompt.value = Prompt.AccessibilityTeaser
        }
        // 전문을 본 뒤 설정으로 넘어가는 사이 1단계 안내가 다시 뜨지 않게 두 경로 모두 기록.
        env.markAccessibilityShown()
        return true
    }

    private fun clearPrompt() {
        _currentPrompt.value = null
    }

    /** 시스템 권한 창을 띄우기 직전. */
    fun onRuntimePermissionRequested() {
        runtimePermissionInFlight = true
        clearPrompt()
    }

    fun onRuntimePermissionResult(result: Map<String, Boolean>) {
        val prompt = env.runtimePermissionPrompt()
        // 요청이 중단되면 빈 결과가 옴. 거부로 남기지 않고 다음에 다시 물음.
        if (prompt == null || result.isEmpty() || env.missingPermissions(prompt.permissions).isEmpty()) {
            runtimePermissionInFlight = false
            return
        }
        // 프로세스가 다시 만들어진 뒤 결과가 오면 꺼져 있음. 거부 기록이 끝나기 전에 같은 권한을 다시 묻지 않게 잡아 둠.
        runtimePermissionInFlight = true
        viewModelScope.launch {
            env.recordPermissionDenied(prompt.denyKey)
            runtimePermissionInFlight = false
            if (isStarted) _currentPrompt.value = Prompt.PermissionDenied
        }
    }

    fun onPermissionDeniedClosed() {
        clearPrompt()
        advancePrompts()
    }

    /** 설정 화면으로 넘어가는 안내의 확인. 돌아오면 [onResume] 에서 이어감. */
    fun onPromptConfirmed() {
        clearPrompt()
    }

    fun onOverlayDenied() {
        clearPrompt()
        // 저장이 끝난 뒤 다음 안내로 넘어감.
        setShareMode(SHARE_MODE_API)
    }

    fun onAccessibilityPromptFinished() {
        clearPrompt()
        refreshAccessibilityGuide()
        advancePrompts()
    }

    fun refreshAccessibilityGuide() {
        viewModelScope.launch { bindAccessibilityGuide() }
    }

    fun dismissAccessibilityGuide() {
        viewModelScope.launch {
            env.dismissAccessibilityGuide()
            bindAccessibilityGuide()
        }
    }

    private suspend fun bindAccessibilityGuide() {
        val visible = !env.isAccessibilityActive() && !env.isAccessibilityGuideDismissed()
        _uiState.update { it.copy(showAccessibilityCard = visible) }
    }

    fun setShareMode(mode: String) {
        if (_uiState.value.shareMode == mode) return
        _uiState.update { it.copy(shareMode = mode) }
        viewModelScope.launch {
            env.saveShareMode(mode)
            if (mode == SHARE_MODE_API) fetchTokenAndVehicles(refreshToken)
            advancePrompts()
        }
    }

    /** 저장된 값이 없으면 Tesla 앱 설치 여부로 정해 저장함. */
    private suspend fun resolveShareMode(): String {
        env.savedShareMode()?.let { return it }
        val mode = if (env.isTeslaAppInstalled()) SHARE_MODE_APP else SHARE_MODE_API
        env.saveShareMode(mode)
        return mode
    }

    private suspend fun updateShareMode() {
        val mode = resolveShareMode()
        if (_uiState.value.shareMode == mode) return
        _uiState.update { it.copy(shareMode = mode) }
        if (mode == SHARE_MODE_API) fetchTokenAndVehicles(refreshToken)
    }

    fun pasteRefreshToken(value: String) {
        refreshTokenInput.setTextAndPlaceCursorAtEnd(value)
    }

    fun saveRefreshToken() {
        val value = refreshTokenInput.text.toString().trim()
        if (value.isEmpty()) return
        setRefreshToken(value)
    }

    private fun setRefreshToken(value: String) {
        if (refreshToken == value) return
        refreshToken = value
        fetchTokenAndVehicles(value)
    }

    private suspend fun applyToken(newToken: Token?) {
        // Token.equals 는 refresh token 만 비교함.
        val changed = !tokenRendered || token != newToken
        token = newToken
        tokenRendered = true
        _uiState.update { it.copy(accessToken = newToken?.accessToken.orEmpty()) }
        if (changed) {
            refreshTokenInput.setTextAndPlaceCursorAtEnd(newToken?.refreshToken.orEmpty())
            if (newToken != null) {
                if (refreshToken != newToken.refreshToken || _uiState.value.vehicles.isEmpty()) {
                    setRefreshToken(newToken.refreshToken)
                } else {
                    AnalysisUtil.log("skip refresh token fetch, token unchanged and vehicles loaded")
                }
            }
        }
        val hasToken = env.loadToken() != null
        _uiState.update { it.copy(hasToken = hasToken) }
    }

    private fun fetchTokenAndVehicles(target: String) {
        if (target.isEmpty()) return
        // App 모드는 토큰을 쓰지 않음. 조회하면 차량 없음 토스트만 뜸.
        if (env.shareModeSync() != SHARE_MODE_API) return
        if (_uiState.value.isCheckingToken) return
        // 조회 → 토큰 반영 → 다시 조회로 도는 것을 막는 조건.
        val tokenChanged = lastFetchedToken != target
        val noVehicles = _uiState.value.vehicles.isEmpty()
        val withinCooldown = env.now() - lastTokenFetchTime < VEHICLE_REFRESH_COOLDOWN_MS
        if (!tokenChanged && !noVehicles && withinCooldown) return

        _uiState.update { it.copy(isCheckingToken = true) }
        viewModelScope.launch {
            try {
                val newToken = env.refreshToken(target)
                if (token != newToken) {
                    applyToken(newToken)
                    env.startTokenWorker()
                }
                val vehicles = env.getVehicles(newToken)
                if (vehicles.isNotEmpty() && env.loadVehicleId() == 0L) {
                    env.saveVehicleId(vehicles[0].id)
                }
                lastFetchedToken = target
                lastTokenFetchTime = env.now()
                setVehicles(vehicles)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AnalysisUtil.error("thread inside error", e)
                AnalysisUtil.recordException(e, "home: refresh token and load vehicles")
            } finally {
                _uiState.update { it.copy(isCheckingToken = false) }
            }
        }
    }

    private suspend fun setVehicles(vehicles: List<Vehicle>) {
        if (_uiState.value.vehicles == vehicles) return
        _uiState.update { it.copy(vehicles = vehicles) }
        selectSavedVehicle(vehicles)
    }

    /** 저장된 차량이 목록에 없으면 첫 차량을 골라 저장함. */
    private suspend fun selectSavedVehicle(vehicles: List<Vehicle>) {
        if (vehicles.isEmpty()) {
            _uiState.update { it.copy(selectedVehicleId = null) }
            return
        }
        val savedId = env.loadVehicleId()
        val selected = vehicles.firstOrNull { it.id == savedId } ?: vehicles[0]
        _uiState.update { it.copy(selectedVehicleId = selected.id) }
        env.saveVehicleId(selected.id)
    }

    fun selectVehicle(id: Long) {
        _uiState.update { it.copy(selectedVehicleId = id) }
        viewModelScope.launch { env.saveVehicleId(id) }
    }

    fun setDefaultSendMode(mode: SendMode) {
        if (_uiState.value.defaultSendMode == mode) return
        _uiState.update { it.copy(defaultSendMode = mode) }
        viewModelScope.launch { env.saveDefaultSendMode(mode) }
    }

    fun setFallbackSendMode(mode: SendMode) {
        if (_uiState.value.fallbackSendMode == mode) return
        _uiState.update { it.copy(fallbackSendMode = mode) }
        viewModelScope.launch { env.saveFallbackSendMode(mode) }
    }

    fun requestTokenClear() {
        if (_currentPrompt.value == null) _currentPrompt.value = Prompt.ClearToken
    }

    fun dismissTokenClear() {
        clearPrompt()
    }

    fun clearToken() {
        clearPrompt()
        viewModelScope.launch {
            _uiState.update { it.copy(vehicles = emptyList(), selectedVehicleId = null) }
            refreshToken = ""
            env.removeTokenAndVehicle()
            applyToken(env.loadToken())
            env.cancelTokenWorker()
        }
    }
}
