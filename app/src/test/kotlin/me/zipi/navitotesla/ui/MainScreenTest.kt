package me.zipi.navitotesla.ui

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.firebase.crashlytics.FirebaseCrashlytics
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.emptyFlow
import me.zipi.navitotesla.R
import me.zipi.navitotesla.TestApplication
import me.zipi.navitotesla.db.AppDatabase
import me.zipi.navitotesla.service.NaviToTeslaAccessibilityService
import me.zipi.navitotesla.ui.home.FakeHomeEnvironment
import me.zipi.navitotesla.ui.home.HomeViewModel
import me.zipi.navitotesla.ui.theme.NaviToTeslaTheme
import me.zipi.navitotesla.util.AnalysisUtil
import me.zipi.navitotesla.util.AppUpdaterUtil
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
@Config(sdk = [33], application = TestApplication::class)
class MainScreenTest {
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
        mockkObject(AppUpdaterUtil)
        coEvery { AppUpdaterUtil.dialog(any(), any()) } just Runs
        mockkObject(PreferencesUtil)
        every { PreferencesUtil.getBooleanSync(any(), any()) } returns false
        coEvery { PreferencesUtil.getBoolean(any(), any()) } returns true
        mockkObject(NaviToTeslaAccessibilityService.Companion)
        coEvery { NaviToTeslaAccessibilityService.isActive(any()) } returns false
        mockkObject(EnablerUtil)
        coEvery { EnablerUtil.getAppEnabled() } returns true
        coEvery { EnablerUtil.getConditionEnabled() } returns false
        coEvery { EnablerUtil.listBluetoothCondition() } returns emptyList()
        mockkObject(AppDatabase.Companion)
        every { AppDatabase.getInstance() } returns
            mockk {
                every { poiAddressDao() } returns
                    mockk {
                        coEvery { findRegisteredPoi() } returns emptyList()
                        coEvery { findRecentPoi(any()) } returns emptyList()
                    }
            }
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    private fun text(id: Int) = compose.activity.getString(id)

    @Test
    fun `하단 탭을 누르면 해당 화면으로 바뀐다`() {
        // 홈 화면이 실제 환경 대신 쓰도록 ViewModel 을 Activity 에 먼저 등록함
        compose.runOnUiThread {
            val factory = viewModelFactory { initializer { HomeViewModel(compose.activity.application, FakeHomeEnvironment()) } }
            ViewModelProvider(compose.activity, factory)[HomeViewModel::class.java]
        }
        compose.setContent { NaviToTeslaTheme { MainScreen(goHome = emptyFlow()) } }
        compose.onNodeWithText(text(R.string.shareMode)).assertExists()

        compose.onNodeWithText(text(R.string.title_favorite)).performClick()
        compose.onNodeWithText(text(R.string.recentDestination)).assertExists()
        compose.onNodeWithText(text(R.string.shareMode)).assertDoesNotExist()

        compose.onNodeWithText(text(R.string.title_setting)).performClick()
        compose.onNodeWithText(text(R.string.appActive)).assertExists()
        compose.onNodeWithText(text(R.string.recentDestination)).assertDoesNotExist()

        compose.onNodeWithText(text(R.string.title_home)).performClick()
        compose.onNodeWithText(text(R.string.shareMode)).assertExists()
    }
}
