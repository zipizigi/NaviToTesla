package me.zipi.navitotesla.util

import androidx.fragment.app.FragmentActivity
import me.zipi.navitotesla.R
import me.zipi.navitotesla.TestApplication
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApplication::class)
class AccessibilityDisclosureShowingTest {
    @Test
    fun `안내를 띄운 화면이 사라지면 표시 중으로 보지 않는다`() {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java)
        val activity = controller.get().apply { setTheme(R.style.Theme_NaviToTesla) }
        controller.setup()

        AccessibilityDisclosure.showTeaser(activity)
        assertTrue(AccessibilityDisclosure.isShowing())

        controller.pause().stop().destroy()
        assertFalse(AccessibilityDisclosure.isShowing())
    }
}
