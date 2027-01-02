package me.zipi.navitotesla.ui.components

import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import me.zipi.navitotesla.TestApplication
import me.zipi.navitotesla.ui.theme.NaviToTeslaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApplication::class)
class AppAlertDialogTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<String>()

    private fun show(cancelable: Boolean = true) {
        compose.setContent {
            NaviToTeslaTheme {
                AppAlertDialog(
                    onDismiss = { events += "dismiss" },
                    message = "본문",
                    confirm = DialogAction("확인") { events += "confirm" },
                    dismiss = DialogAction("취소") { events += "cancel" },
                    cancelable = cancelable,
                )
            }
        }
        compose.waitForIdle()
    }

    private fun pressBack() {
        compose.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun `버튼을 누르면 onDismiss 뒤에 버튼 동작이 불린다`() {
        show()

        compose.onNodeWithText("확인").performClick()
        compose.onNodeWithText("취소").performClick()

        assertEquals(listOf("dismiss", "confirm", "dismiss", "cancel"), events)
    }

    @Test
    fun `cancelable 이면 뒤로 가기로 onDismiss 가 불린다`() {
        show()

        pressBack()

        assertEquals(listOf("dismiss"), events)
    }

    @Test
    fun `cancelable 이 아니면 뒤로 가기로 닫히지 않는다`() {
        show(cancelable = false)

        pressBack()

        assertEquals(emptyList<String>(), events)
        compose.onNodeWithText("본문").assertExists()
    }
}
