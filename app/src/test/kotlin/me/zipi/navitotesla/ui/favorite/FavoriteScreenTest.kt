package me.zipi.navitotesla.ui.favorite

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.fragment.app.FragmentActivity
import com.google.firebase.crashlytics.FirebaseCrashlytics
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import me.zipi.navitotesla.R
import me.zipi.navitotesla.TestApplication
import me.zipi.navitotesla.db.AppDatabase
import me.zipi.navitotesla.db.PoiAddressDao
import me.zipi.navitotesla.db.PoiAddressEntity
import me.zipi.navitotesla.ui.RegisterActivityRule
import me.zipi.navitotesla.ui.theme.NaviToTeslaTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApplication::class, qualifiers = "w400dp-h1200dp")
class FavoriteScreenTest {
    @get:Rule(order = 0)
    val activityRule = RegisterActivityRule(FragmentActivity::class.java)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<FragmentActivity>()

    private val dao = mockk<PoiAddressDao>(relaxUnitFun = true)

    @Before
    fun setUp() {
        mockkStatic(FirebaseCrashlytics::class)
        every { FirebaseCrashlytics.getInstance() } returns mockk(relaxed = true)
        mockkObject(AppDatabase.Companion)
        every { AppDatabase.getInstance() } returns mockk { every { poiAddressDao() } returns dao }
        coEvery { dao.findRegisteredPoi() } returns listOf(PoiAddressEntity(poi = "집", roadAddress = "서울 1", registered = true))
        coEvery { dao.findRecentPoi(any()) } returns listOf(PoiAddressEntity(poi = "회사", roadAddress = "서울 2"))
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    private fun text(id: Int) = compose.activity.getString(id)

    private fun show() {
        compose.setContent { NaviToTeslaTheme { FavoriteScreen() } }
    }

    @Test
    fun `등록 목록과 최근 목록을 그린다`() {
        show()

        listOf("집", "서울 1", "회사", "서울 2").forEach { compose.onNodeWithText(it).assertExists() }
    }

    @Test
    fun `삭제 확인에서 취소하면 목록이 그대로다`() {
        show()

        compose.onNodeWithContentDescription(text(R.string.delete)).performClick()
        compose.onNodeWithText(text(R.string.confirmRemoveFavorite)).assertExists()
        compose.onNodeWithText(text(R.string.cancel)).performClick()

        compose.onNodeWithText(text(R.string.confirmRemoveFavorite)).assertDoesNotExist()
        compose.onNodeWithText("집").assertExists()
        coVerify(exactly = 0) { dao.delete(any()) }
    }
}
