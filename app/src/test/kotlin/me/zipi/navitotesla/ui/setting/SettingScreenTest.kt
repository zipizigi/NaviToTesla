package me.zipi.navitotesla.ui.setting

import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.fragment.app.FragmentActivity
import com.google.firebase.crashlytics.FirebaseCrashlytics
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import me.zipi.navitotesla.R
import me.zipi.navitotesla.TestApplication
import me.zipi.navitotesla.service.NaviToTeslaAccessibilityService
import me.zipi.navitotesla.ui.RegisterActivityRule
import me.zipi.navitotesla.ui.theme.NaviToTeslaTheme
import me.zipi.navitotesla.util.AnalysisUtil
import me.zipi.navitotesla.util.EnablerUtil
import me.zipi.navitotesla.util.PreferencesUtil
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApplication::class, qualifiers = "w400dp-h1200dp")
class SettingScreenTest {
    @get:Rule(order = 0)
    val activityRule = RegisterActivityRule(FragmentActivity::class.java)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<FragmentActivity>()

    @Before
    fun setUp() {
        mockkStatic(FirebaseCrashlytics::class)
        every { FirebaseCrashlytics.getInstance() } returns mockk(relaxed = true)
        mockkObject(AnalysisUtil)
        every { AnalysisUtil.log(any()) } just Runs
        mockkObject(PreferencesUtil)
        every { PreferencesUtil.getBooleanSync(any(), any()) } returns false
        coEvery { PreferencesUtil.getBoolean(any(), any()) } returns true
        mockkObject(NaviToTeslaAccessibilityService.Companion)
        coEvery { NaviToTeslaAccessibilityService.isActive(any()) } returns false
        mockkObject(EnablerUtil)
        coEvery { EnablerUtil.getAppEnabled() } returns true
        coEvery { EnablerUtil.getConditionEnabled() } returns false
        coEvery { EnablerUtil.listBluetoothCondition() } returns emptyList()
        coEvery { EnablerUtil.setAppEnabled(any()) } returns Unit
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    private fun text(id: Int) = compose.activity.getString(id)

    private fun show() {
        val diagnostics = DiagnosticStatus(notification = true, notificationListener = true, overlay = true)
        val viewModel = SettingViewModel(compose.activity.application, Dispatchers.Unconfined) { diagnostics }
        compose.setContent { NaviToTeslaTheme { SettingScreen(viewModel) } }
    }

    @Test
    fun `앱 활성화 라디오를 누르면 저장하고 선택이 바뀐다`() {
        show()
        // 라디오 묶음 순서: 접근성, 앱 활성화, 조건
        val enable = compose.onAllNodesWithText(text(R.string.enable))[1]
        val disable = compose.onAllNodesWithText(text(R.string.disable))[1]
        enable.assertIsSelected()

        disable.performScrollTo().performClick()

        disable.assertIsSelected()
        enable.assertIsNotSelected()
        coVerify(exactly = 1) { EnablerUtil.setAppEnabled(false) }
    }

    @Test
    fun `점검 카드를 누르면 펼쳐져 점검 항목이 보인다`() {
        show()
        compose.onNodeWithText(text(R.string.diagPermNotificationListener)).assertDoesNotExist()

        compose.onNodeWithText(text(R.string.sectionDiagnostics)).performScrollTo().performClick()

        compose.onNodeWithText(text(R.string.diagPermNotificationListener)).assertExists()
        compose.onNodeWithText(text(R.string.diagPermOverlay)).assertExists()
    }
}
