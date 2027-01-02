package me.zipi.navitotesla.ui.favorite

import android.app.Application
import com.google.firebase.crashlytics.FirebaseCrashlytics
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.zipi.navitotesla.R
import me.zipi.navitotesla.TestApplication
import me.zipi.navitotesla.db.AppDatabase
import me.zipi.navitotesla.db.PoiAddressDao
import me.zipi.navitotesla.db.PoiAddressEntity
import me.zipi.navitotesla.model.Poi
import me.zipi.navitotesla.service.poifinder.KakaoPoiFinder
import me.zipi.navitotesla.util.AnalysisUtil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = TestApplication::class)
class FavoriteDialogViewModelTest {
    private val dao = mockk<PoiAddressDao>(relaxUnitFun = true)
    private val application = mockk<Application>()
    private val poi = Poi(poiName = "집", roadAddress = "서울 도로 1", address = "서울 지번 2", latitude = "37.1", longitude = "127.1")
    private lateinit var viewModel: FavoriteDialogViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        mockkStatic(FirebaseCrashlytics::class)
        every { FirebaseCrashlytics.getInstance() } returns mockk(relaxed = true)
        mockkObject(AppDatabase.Companion)
        every { AppDatabase.getInstance() } returns mockk { every { poiAddressDao() } returns dao }
        mockkObject(AnalysisUtil)
        every { AnalysisUtil.makeToast(any(), any(), any()) } just Runs
        every { application.getString(any()) } answers { firstArg<Int>().toString() }
        mockkConstructor(KakaoPoiFinder::class)
        coEvery { anyConstructed<KakaoPoiFinder>().listPoiAddress(any()) } returns listOf(poi)
        viewModel = FavoriteDialogViewModel(application)
    }

    @After
    fun tearDown() {
        unmockkAll()
        Dispatchers.resetMain()
    }

    @Test
    fun `prefill 로 열면 재검색 없이 채우고 주소 종류에 따라 바꾼다`() {
        viewModel.open(poi)

        assertEquals("집", viewModel.destination.text.toString())
        assertEquals("서울 도로 1", viewModel.address.text.toString())
        viewModel.selectAddressType(AddressType.Gps)
        assertEquals("37.1,127.1", viewModel.address.text.toString())
        coVerify(exactly = 0) { anyConstructed<KakaoPoiFinder>().listPoiAddress(any()) }
    }

    @Test
    fun `search 는 첫 결과의 주소를 선택한 종류로 채운다`() =
        runTest {
            viewModel.open()
            viewModel.selectAddressType(AddressType.Lot)

            viewModel.search()

            assertEquals(listOf(poi), viewModel.uiState.value.poiList)
            assertEquals("서울 지번 2", viewModel.address.text.toString())
        }

    @Test
    fun `이름이나 주소가 없으면 저장하지 않고 경고한다`() {
        viewModel.open()
        viewModel.save {}
        viewModel.open(Poi(poiName = "집"))
        viewModel.save {}

        verify { application.getString(R.string.emptyPoiName) }
        verify { application.getString(R.string.addressNotFound) }
        coVerify(exactly = 0) { dao.insertPoi(any()) }
    }

    @Test
    fun `같은 이름의 즐겨찾기가 있으면 저장하지 않는다`() =
        runTest {
            coEvery { dao.findRegisteredByPoi("집") } returns PoiAddressEntity(poi = "집")
            viewModel.open(poi)

            viewModel.save {}

            coVerify(exactly = 0) { dao.insertPoi(any()) }
            assertTrue(viewModel.uiState.value.visible)
        }

    @Test
    fun `저장하면 등록 항목을 넣고 닫은 뒤 알린다`() =
        runTest {
            coEvery { dao.findRegisteredByPoi("집") } returns null
            val inserted = slot<PoiAddressEntity>()
            coEvery { dao.insertPoi(capture(inserted)) } just Runs
            viewModel.open(poi)
            var saved = false

            viewModel.save { saved = true }

            assertEquals("서울 도로 1", inserted.captured.roadAddress)
            assertTrue(inserted.captured.isRegistered())
            assertFalse(viewModel.uiState.value.visible)
            assertTrue(saved)
        }
}
