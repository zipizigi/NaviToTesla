package me.zipi.navitotesla.ui.favorite

import android.app.Application
import com.google.firebase.crashlytics.FirebaseCrashlytics
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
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
import me.zipi.navitotesla.AppRepository
import me.zipi.navitotesla.TestApplication
import me.zipi.navitotesla.db.AppDatabase
import me.zipi.navitotesla.db.PoiAddressDao
import me.zipi.navitotesla.db.PoiAddressEntity
import me.zipi.navitotesla.util.AnalysisUtil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = TestApplication::class)
class FavoriteViewModelTest {
    private val dao = mockk<PoiAddressDao>(relaxUnitFun = true)
    private val repository = mockk<AppRepository>()
    private val registered = PoiAddressEntity(poi = "집", roadAddress = "서울 1", registered = true)
    private val recent = PoiAddressEntity(poi = "회사", roadAddress = "서울 2")
    private lateinit var viewModel: FavoriteViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        mockkStatic(FirebaseCrashlytics::class)
        every { FirebaseCrashlytics.getInstance() } returns mockk(relaxed = true)
        mockkObject(AppDatabase.Companion)
        every { AppDatabase.getInstance() } returns mockk { every { poiAddressDao() } returns dao }
        mockkObject(AppRepository.Companion)
        every { AppRepository.getInstance() } returns repository
        mockkObject(AnalysisUtil)
        every { AnalysisUtil.recordException(any<Throwable>(), any()) } just Runs
        coEvery { dao.findRegisteredPoi() } returns listOf(registered)
        coEvery { dao.findRecentPoi(25) } returns listOf(recent)
        viewModel = FavoriteViewModel(mockk<Application>())
    }

    @After
    fun tearDown() {
        unmockkAll()
        Dispatchers.resetMain()
    }

    @Test
    fun `refresh 는 등록 목록과 최근 목록을 읽는다`() =
        runTest {
            viewModel.refresh()

            assertEquals(listOf(registered), viewModel.uiState.value.registered)
            assertEquals(listOf(recent), viewModel.uiState.value.recent)
        }

    @Test
    fun `remove 는 삭제한 뒤 목록을 다시 읽는다`() =
        runTest {
            viewModel.remove(registered)

            coVerifyOrder {
                dao.delete(registered)
                dao.findRegisteredPoi()
                dao.findRecentPoi(25)
            }
        }

    @Test
    fun `clearRecent 는 실패해도 목록을 다시 읽는다`() =
        runTest {
            coEvery { repository.clearAllPoi() } throws IllegalStateException()

            viewModel.clearRecent()

            coVerify { dao.findRecentPoi(25) }
        }

    @Test
    fun `dismissConfirm 은 확인 대기를 지운다`() {
        viewModel.requestConfirm(FavoriteConfirm.ClearRecent)
        assertEquals(FavoriteConfirm.ClearRecent, viewModel.uiState.value.confirm)

        viewModel.dismissConfirm()

        assertNull(viewModel.uiState.value.confirm)
    }
}
