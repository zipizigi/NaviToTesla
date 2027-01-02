package me.zipi.navitotesla.ui.setting

import androidx.test.core.app.ApplicationProvider
import com.google.firebase.crashlytics.FirebaseCrashlytics
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.zipi.navitotesla.TestApplication
import me.zipi.navitotesla.service.NaviToTeslaAccessibilityService
import me.zipi.navitotesla.util.AnalysisUtil
import me.zipi.navitotesla.util.EnablerUtil
import me.zipi.navitotesla.util.PreferencesUtil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * `SettingViewModel` 은 동작/조건 토글의 상태 소유 및 저장 책임을 가진다.
 *
 * 회귀 방지 핵심: **저장된 상태를 화면으로 "로드"하는 경로는 절대 저장소에 다시 쓰면 안 된다.**
 * 과거에는 LiveData 옵저버가 초기 기본값(condition=false)을 그대로 persist 하여
 * 사용자가 켜 둔 조건이 화면 재진입마다 false 로 덮어써졌다(= 리뷰의 "계속 비활성으로 바뀜").
 * 저장은 오직 사용자가 실제로 토글을 바꿨을 때만 일어나야 한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = TestApplication::class)
class SettingViewModelTest {
    private lateinit var viewModel: SettingViewModel
    private var diagnostics = DiagnosticStatus(notification = true, notificationListener = true, overlay = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())

        mockkStatic(FirebaseCrashlytics::class)
        every { FirebaseCrashlytics.getInstance() } returns mockk(relaxed = true)
        mockkObject(AnalysisUtil)
        every { AnalysisUtil.log(any()) } returns Unit

        mockkObject(EnablerUtil)
        coEvery { EnablerUtil.getAppEnabled() } returns true
        coEvery { EnablerUtil.getConditionEnabled() } returns false
        coEvery { EnablerUtil.listBluetoothCondition() } returns emptyList()
        coEvery { EnablerUtil.setAppEnabled(any()) } returns Unit
        coEvery { EnablerUtil.setConditionEnabled(any()) } returns Unit

        mockkObject(PreferencesUtil)
        coEvery { PreferencesUtil.put(any<String>(), any<Boolean>()) } returns true

        mockkObject(NaviToTeslaAccessibilityService.Companion)
        coEvery { NaviToTeslaAccessibilityService.setConsent(any()) } returns Unit

        viewModel = SettingViewModel(ApplicationProvider.getApplicationContext(), UnconfinedTestDispatcher()) { diagnostics }
    }

    @After
    fun tearDown() {
        unmockkAll()
        Dispatchers.resetMain()
    }

    @Test
    fun `loadStates 는 저장된 값을 반영하고 저장소에 다시 쓰지 않는다`() =
        runTest {
            coEvery { EnablerUtil.getAppEnabled() } returns false
            coEvery { EnablerUtil.getConditionEnabled() } returns true

            viewModel.loadStates()

            assertEquals(false, viewModel.uiState.value.isAppEnabled)
            assertEquals(true, viewModel.uiState.value.isConditionEnabled)
            coVerify(exactly = 0) { EnablerUtil.setAppEnabled(any()) }
            coVerify(exactly = 0) { EnablerUtil.setConditionEnabled(any()) }
        }

    @Test
    fun `사용자가 조건을 켜면 true 가 저장되고 값이 갱신된다`() =
        runTest {
            // 현재 isConditionEnabled 기본값 = false
            viewModel.setConditionEnabledByUser(true)

            assertEquals(true, viewModel.uiState.value.isConditionEnabled)
            coVerify(exactly = 1) { EnablerUtil.setConditionEnabled(true) }
        }

    @Test
    fun `현재와 같은 값으로 조건 토글을 호출하면(복원-기본값 재방출) 저장하지 않는다`() =
        runTest {
            // 현재 isConditionEnabled 기본값 = false. 복원/초기 재방출 시 같은 false 가 들어온다.
            viewModel.setConditionEnabledByUser(false)

            coVerify(exactly = 0) { EnablerUtil.setConditionEnabled(any()) }
        }

    @Test
    fun `사용자가 앱 동작을 끄면 false 가 저장되고 값이 갱신된다`() =
        runTest {
            // 현재 isAppEnabled 기본값 = true
            viewModel.setAppEnabledByUser(false)

            assertEquals(false, viewModel.uiState.value.isAppEnabled)
            coVerify(exactly = 1) { EnablerUtil.setAppEnabled(false) }
        }

    @Test
    fun `현재와 같은 값으로 앱 동작 토글을 호출하면 저장하지 않는다`() =
        runTest {
            // 현재 isAppEnabled 기본값 = true
            viewModel.setAppEnabledByUser(true)

            coVerify(exactly = 0) { EnablerUtil.setAppEnabled(any()) }
        }

    @Test
    fun `점검 카드는 실패 항목이 있으면 펼치고 사용자가 접으면 새로고침해도 접힘을 유지한다`() {
        diagnostics = DiagnosticStatus(notification = false, notificationListener = true, overlay = true)
        viewModel.refreshDiagnostics()
        assertEquals(true, viewModel.uiState.value.isDiagnosticsExpanded)

        viewModel.toggleDiagnostics()
        viewModel.refreshDiagnostics()
        assertEquals(false, viewModel.uiState.value.isDiagnosticsExpanded)

        viewModel.resetDiagnosticsToggle()
        assertEquals(true, viewModel.uiState.value.isDiagnosticsExpanded)
    }

    @Test
    fun `중복 목적지 처리를 고르면 선택이 반영되고 저장된다`() =
        runTest {
            viewModel.setDuplicatePoiPopup(false)

            assertEquals(false, viewModel.uiState.value.showDuplicatePoiPopup)
            coVerify(exactly = 1) { PreferencesUtil.put("duplicatePoiSelection", false) }
        }

    @Test
    fun `동의한 상태에서 접근성을 끄면 동의를 회수하고 서비스가 켜져 있으면 안내한다`() =
        runTest {
            coEvery { NaviToTeslaAccessibilityService.isConsented() } returns true
            every { NaviToTeslaAccessibilityService.isAccessibilityServiceEnabled(any()) } returns true

            viewModel.revokeAccessibilityConsent()

            assertEquals(false, viewModel.uiState.value.isAccessibilityActive)
            assertEquals(SettingDialog.DisableAccessibility, viewModel.uiState.value.dialog)
            coVerify(exactly = 1) { NaviToTeslaAccessibilityService.setConsent(false) }
        }

    @Test
    fun `동의한 적이 없으면 접근성 끄기는 저장도 안내도 하지 않는다`() =
        runTest {
            coEvery { NaviToTeslaAccessibilityService.isConsented() } returns false

            viewModel.revokeAccessibilityConsent()

            assertEquals(null, viewModel.uiState.value.dialog)
            coVerify(exactly = 0) { NaviToTeslaAccessibilityService.setConsent(any()) }
        }

    @Test
    fun `접근성을 켤 때 동의가 필요하면 동의 창을 요청하고 결과가 오면 닫는다`() =
        runTest {
            coEvery { NaviToTeslaAccessibilityService.isActive(any()) } returns false

            viewModel.enableAccessibility()

            assertEquals(false, viewModel.uiState.value.isAccessibilityActive)
            assertEquals(SettingDialog.AccessibilityConsent, viewModel.uiState.value.dialog)

            viewModel.onAccessibilityConsentFinished(true)

            assertEquals(true, viewModel.uiState.value.isAccessibilityActive)
            assertEquals(null, viewModel.uiState.value.dialog)
        }

    @Test
    fun `이미 동작 중이면 접근성 켜기는 동의 창 없이 바로 켜진다`() =
        runTest {
            coEvery { NaviToTeslaAccessibilityService.isActive(any()) } returns true

            viewModel.enableAccessibility()

            assertEquals(true, viewModel.uiState.value.isAccessibilityActive)
            assertEquals(null, viewModel.uiState.value.dialog)
        }
}
