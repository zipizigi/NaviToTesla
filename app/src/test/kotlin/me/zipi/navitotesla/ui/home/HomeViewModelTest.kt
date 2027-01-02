package me.zipi.navitotesla.ui.home

import com.google.firebase.crashlytics.FirebaseCrashlytics
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeoutOrNull
import me.zipi.navitotesla.TestApplication
import me.zipi.navitotesla.model.SendMode
import me.zipi.navitotesla.model.Token
import me.zipi.navitotesla.model.Vehicle
import me.zipi.navitotesla.util.AnalysisUtil
import me.zipi.navitotesla.util.RuntimePermissions
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val DENY_KEY = "denyNotificationPermission"
private const val PERMISSION = "android.permission.POST_NOTIFICATIONS"

internal class FakeHomeEnvironment : HomeEnvironment {
    var shareMode: String? = SHARE_MODE_API
    var permissionGranted = true
    val deniedKeys = mutableSetOf<String>()
    var listenerEnabled = true
    var overlayAllowed = true
    var teslaAppInstalled = true
    var accessibilityActive = false
    var accessibilityAutoShow = false
    var accessibilityDialogShowing = false
    var accessibilityShownCount = 0
    var token: Token? = null
    var vehicles = emptyList<Vehicle>()
    var vehicleId = 0L
    var refreshCount = 0

    override fun now() = 1_000_000_000L

    override suspend fun isPrefsAvailable() = true

    override fun shareModeSync() = shareMode

    override suspend fun savedShareMode() = shareMode

    override suspend fun saveShareMode(mode: String) {
        shareMode = mode
    }

    override suspend fun defaultSendMode() = SendMode.ROAD

    override suspend fun fallbackSendMode() = SendMode.ROAD

    override suspend fun saveDefaultSendMode(mode: SendMode) = Unit

    override suspend fun saveFallbackSendMode(mode: SendMode) = Unit

    override suspend fun loadToken() = token

    override suspend fun removeTokenAndVehicle() {
        token = null
        vehicleId = 0L
    }

    override suspend fun refreshToken(refreshToken: String): Token? {
        refreshCount++
        return token
    }

    override suspend fun getVehicles(token: Token?) = vehicles

    override suspend fun loadVehicleId() = vehicleId

    override suspend fun saveVehicleId(id: Long) {
        vehicleId = id
    }

    override suspend fun startTokenWorker() = Unit

    override fun cancelTokenWorker() = Unit

    override fun runtimePermissionPrompt() = RuntimePermissions.Prompt(listOf(PERMISSION), 1, DENY_KEY)

    override fun missingPermissions(permissions: List<String>) = if (permissionGranted) emptyList() else permissions

    override suspend fun isPermissionDenied(denyKey: String) = denyKey in deniedKeys

    override suspend fun recordPermissionDenied(denyKey: String) {
        deniedKeys += denyKey
    }

    override suspend fun isNotificationListenerEnabled() = listenerEnabled

    override fun canDrawOverlays() = overlayAllowed

    override fun isTeslaAppInstalled() = teslaAppInstalled

    override fun isAccessibilityDialogShowing() = accessibilityDialogShowing

    override suspend fun isAccessibilityActive() = accessibilityActive

    override suspend fun shouldAutoShowAccessibility() = accessibilityAutoShow && accessibilityShownCount == 0

    override suspend fun markAccessibilityShown() {
        accessibilityShownCount++
    }

    override fun isAccessibilityGuideDismissed() = false

    override suspend fun dismissAccessibilityGuide() = Unit

    override fun currentVersion() = "1.0"

    override suspend fun isUpdateAvailable() = false
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = TestApplication::class)
class HomeViewModelTest {
    private val env = FakeHomeEnvironment()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        mockkStatic(FirebaseCrashlytics::class)
        every { FirebaseCrashlytics.getInstance() } returns mockk(relaxed = true)
        mockkObject(AnalysisUtil)
        every { AnalysisUtil.log(any()) } returns Unit
    }

    @After
    fun tearDown() {
        unmockkAll()
        Dispatchers.resetMain()
    }

    private fun viewModel() = HomeViewModel(mockk(relaxed = true), env)

    private fun HomeViewModel.open() {
        onViewCreated()
        onStart()
        onResume()
    }

    private suspend fun HomeViewModel.updateCheckRequested() = withTimeoutOrNull(100) { updateCheckRequests.first() } != null

    @Test
    fun `런타임 권한을 거부하면 거부 안내 뒤 다음 안내로 넘어간다`() =
        runTest {
            env.permissionGranted = false
            env.listenerEnabled = false
            val viewModel = viewModel()
            viewModel.open()
            assertEquals(Prompt.RuntimePermission(1, listOf(PERMISSION)), viewModel.currentPrompt.value)

            viewModel.onRuntimePermissionRequested()
            viewModel.onPause()
            viewModel.onRuntimePermissionResult(mapOf(PERMISSION to false))
            viewModel.onResume()
            assertEquals(Prompt.PermissionDenied, viewModel.currentPrompt.value)
            assertTrue(DENY_KEY in env.deniedKeys)

            viewModel.onPermissionDeniedClosed()
            assertEquals(Prompt.NotificationListener, viewModel.currentPrompt.value)
        }

    @Test
    fun `권한 요청이 중단되면 거부로 남기지 않고 다시 묻는다`() =
        runTest {
            env.permissionGranted = false
            val viewModel = viewModel()
            viewModel.open()
            viewModel.onRuntimePermissionRequested()
            viewModel.onPause()
            viewModel.onRuntimePermissionResult(emptyMap())
            viewModel.onResume()

            assertTrue(env.deniedKeys.isEmpty())
            assertEquals(Prompt.RuntimePermission(1, listOf(PERMISSION)), viewModel.currentPrompt.value)
        }

    @Test
    fun `시스템 권한 창이 떠 있는 동안에는 다른 안내를 내지 않는다`() =
        runTest {
            env.permissionGranted = false
            env.listenerEnabled = false
            val viewModel = viewModel()
            viewModel.open()
            viewModel.onRuntimePermissionRequested()
            viewModel.onResume()

            assertNull(viewModel.currentPrompt.value)
        }

    @Test
    fun `알림 접근이 꺼져 있으면 안내가 뜨고 설정에서 허용하고 돌아오면 업데이트 확인으로 넘어간다`() =
        runTest {
            env.listenerEnabled = false
            val viewModel = viewModel()
            viewModel.open()
            assertEquals(Prompt.NotificationListener, viewModel.currentPrompt.value)
            assertFalse(viewModel.updateCheckRequested())

            viewModel.onPromptConfirmed()
            viewModel.onPause()
            env.listenerEnabled = true
            viewModel.onResume()

            assertNull(viewModel.currentPrompt.value)
            assertTrue(viewModel.updateCheckRequested())
        }

    @Test
    fun `오버레이를 거부하면 API 모드로 바꾸고 다음 안내로 넘어간다`() =
        runTest {
            env.shareMode = SHARE_MODE_APP
            env.overlayAllowed = false
            env.accessibilityAutoShow = true
            val viewModel = viewModel()
            viewModel.open()
            assertEquals(Prompt.Overlay, viewModel.currentPrompt.value)

            viewModel.onOverlayDenied()

            assertEquals(SHARE_MODE_API, env.shareMode)
            assertEquals(SHARE_MODE_API, viewModel.uiState.value.shareMode)
            assertEquals(Prompt.AccessibilityTeaser, viewModel.currentPrompt.value)
        }

    @Test
    fun `저장된 전송 방법이 없으면 Tesla 앱 설치 여부로 정한다`() =
        runTest {
            env.shareMode = null
            env.teslaAppInstalled = false
            val viewModel = viewModel()
            viewModel.open()

            assertEquals(SHARE_MODE_API, env.shareMode)
            assertEquals(SHARE_MODE_API, viewModel.uiState.value.shareMode)
        }

    @Test
    fun `알림으로 들어온 접근성 요청이 다른 안내보다 먼저 처리된다`() =
        runTest {
            env.permissionGranted = false
            env.listenerEnabled = false
            val viewModel = viewModel()
            viewModel.requestAccessibilityPrompt()
            viewModel.open()
            assertEquals(Prompt.AccessibilityConsent, viewModel.currentPrompt.value)
            assertFalse(viewModel.accessibilityPromptRequested)
            assertEquals(1, env.accessibilityShownCount)

            viewModel.onAccessibilityPromptFinished()

            assertNotNull(viewModel.currentPrompt.value as? Prompt.RuntimePermission)
        }

    @Test
    fun `접근성이 이미 켜져 있으면 알림 요청을 버리고 다음 순서로 간다`() =
        runTest {
            env.accessibilityActive = true
            env.listenerEnabled = false
            val viewModel = viewModel()
            viewModel.requestAccessibilityPrompt()
            viewModel.open()

            assertFalse(viewModel.accessibilityPromptRequested)
            assertEquals(Prompt.NotificationListener, viewModel.currentPrompt.value)
        }

    @Test
    fun `안내가 떠 있으면 다시 보여도 새 안내를 내지 않는다`() =
        runTest {
            env.listenerEnabled = false
            val viewModel = viewModel()
            viewModel.open()
            viewModel.onPause()
            viewModel.requestAccessibilityPrompt()
            viewModel.onResume()

            assertEquals(Prompt.NotificationListener, viewModel.currentPrompt.value)
            assertTrue(viewModel.accessibilityPromptRequested)
        }

    @Test
    fun `접근성 안내 창이 떠 있는 동안에는 다른 안내를 내지 않는다`() =
        runTest {
            env.listenerEnabled = false
            env.accessibilityDialogShowing = true
            val viewModel = viewModel()
            viewModel.open()

            assertNull(viewModel.currentPrompt.value)
        }

    @Test
    fun `토큰이 있으면 한 번만 조회하고 첫 차량을 선택해 저장한다`() =
        runTest {
            env.token = Token("r.r.r", "access")
            env.vehicles = listOf(Vehicle(7, 70, "car", "online"))
            val viewModel = viewModel()
            viewModel.open()
            viewModel.onResume()

            assertEquals(1, env.refreshCount)
            assertEquals(7L, viewModel.uiState.value.selectedVehicleId)
            assertEquals(7L, env.vehicleId)
            assertEquals("r.r.r", viewModel.refreshTokenInput.text.toString())
            assertFalse(viewModel.uiState.value.isCheckingToken)
        }

    @Test
    fun `토큰을 삭제하면 입력과 차량 목록이 비워진다`() =
        runTest {
            env.token = Token("r.r.r", "access")
            env.vehicles = listOf(Vehicle(7, 70, "car", "online"))
            val viewModel = viewModel()
            viewModel.open()
            viewModel.requestTokenClear()
            viewModel.clearToken()

            assertEquals("", viewModel.refreshTokenInput.text.toString())
            assertEquals("", viewModel.uiState.value.accessToken)
            assertFalse(viewModel.uiState.value.hasToken)
            assertTrue(
                viewModel.uiState.value.vehicles
                    .isEmpty(),
            )
        }

    @Test
    fun `붙여넣은 토큰은 앞뒤 공백 없이 저장하면 조회하고 화면이 다시 만들어지면 저장된 값으로 돌아간다`() =
        runTest {
            env.token = Token("r.r.r", "access")
            val viewModel = viewModel()
            viewModel.open()

            viewModel.pasteRefreshToken(" n.n.n ")
            viewModel.saveRefreshToken()
            assertEquals(2, env.refreshCount)

            viewModel.onViewCreated()
            assertEquals("r.r.r", viewModel.refreshTokenInput.text.toString())
        }
}
