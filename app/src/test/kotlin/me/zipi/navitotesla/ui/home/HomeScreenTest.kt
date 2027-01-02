package me.zipi.navitotesla.ui.home

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.fragment.app.FragmentActivity
import com.google.firebase.crashlytics.FirebaseCrashlytics
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import me.zipi.navitotesla.R
import me.zipi.navitotesla.TestApplication
import me.zipi.navitotesla.ui.RegisterActivityRule
import me.zipi.navitotesla.ui.theme.NaviToTeslaTheme
import me.zipi.navitotesla.util.AnalysisUtil
import me.zipi.navitotesla.util.AppUpdaterUtil
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApplication::class)
class HomeScreenTest {
    @get:Rule(order = 0)
    val activityRule = RegisterActivityRule(FragmentActivity::class.java)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<FragmentActivity>()

    private val env = FakeHomeEnvironment()

    @Before
    fun setUp() {
        mockkStatic(FirebaseCrashlytics::class)
        every { FirebaseCrashlytics.getInstance() } returns mockk(relaxed = true)
        mockkObject(AnalysisUtil)
        every { AnalysisUtil.log(any()) } just Runs
        mockkObject(AppUpdaterUtil)
        coEvery { AppUpdaterUtil.dialog(any(), any()) } just Runs
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    private fun text(id: Int) = compose.activity.getString(id)

    private fun show() {
        val viewModel = HomeViewModel(compose.activity.application, env)
        compose.setContent { NaviToTeslaTheme { HomeScreen(viewModel) } }
    }

    @Test
    fun `currentPrompt 의 안내 대화상자 하나만 보인다`() {
        env.shareMode = SHARE_MODE_APP
        env.listenerEnabled = false
        env.overlayAllowed = false
        show()

        compose.onNodeWithText(text(R.string.guideGrantPermission)).assertExists()
        compose.onNodeWithText(text(R.string.guideGrantOverlayPermission)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.dialogClearTokenTitle)).assertDoesNotExist()
    }

    @Test
    fun `Tesla 앱이 없으면 Tesla 앱 전송 방법은 비활성이다`() {
        env.teslaAppInstalled = false
        show()

        compose.onNodeWithText(text(R.string.usingTeslaApp)).assertIsNotEnabled()
        compose.onNodeWithText(text(R.string.usingTeslaApi)).assertIsEnabled()
    }
}
