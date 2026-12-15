package me.zipi.navitotesla.service.poifinder

import com.google.firebase.crashlytics.FirebaseCrashlytics
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import me.zipi.navitotesla.exception.DuplicatePoiException
import me.zipi.navitotesla.model.Poi
import me.zipi.navitotesla.util.AnalysisUtil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PoiFinderFindPoiTest {
    @Before
    fun setUp() {
        mockkStatic(FirebaseCrashlytics::class)
        every { FirebaseCrashlytics.getInstance() } returns mockk(relaxed = true)
        mockkObject(AnalysisUtil)
        every { AnalysisUtil.warn(any(), any()) } returns Unit
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    private fun poi(
        name: String,
        road: String,
    ) = Poi(poiName = name, roadAddress = road)

    private fun finder(
        vararg candidates: Poi,
        tagged: Boolean = true,
    ): PoiFinder =
        object : PoiFinder {
            override suspend fun listPoiAddress(poiName: String) = candidates.toList()

            override fun stripNameTag(name: String) = if (tagged) TMapPoiFinder().stripNameTag(name) else name

            override fun parseDestination(notificationText: String) = notificationText

            override fun ignoreReason(
                notificationTitle: String,
                notificationText: String,
            ): IgnoreReason? = null
        }

    @Test
    fun `꼬리표만 다른 단건은 꼬리표 없는 이름으로 반환`() =
        runTest {
            val found =
                finder(poi("가나다반점 역삼점[중식]", "서울 강남구 테헤란로 1"))
                    .findPoi("가나다반점 역삼점", "com.skt.tmap.ku")

            assertEquals("가나다반점 역삼점", found.poiName)
            assertEquals("서울 강남구 테헤란로 1", found.getRoadAddress())
            assertEquals("com.skt.tmap.ku", found.packageName)
        }

    @Test
    fun `완전 일치가 있으면 꼬리표 후보는 보지 않음`() =
        runTest {
            val found =
                finder(poi("서울역", "서울 용산구 한강대로 405"), poi("서울역[공항철도]", "서울 용산구 청파로 378"))
                    .findPoi("서울역")

            assertEquals("서울 용산구 한강대로 405", found.getRoadAddress())
        }

    @Test
    fun `화면 이름에 꼬리표가 있으면 그대로 일치`() =
        runTest {
            val found =
                finder(poi("서울역[공항철도]", "서울 용산구 청파로 378"), poi("서울역[GTX-A]", "서울 중구 통일로 1"))
                    .findPoi("서울역[공항철도]")

            assertEquals("서울역[공항철도]", found.poiName)
            assertEquals("서울 용산구 청파로 378", found.getRoadAddress())
        }

    @Test
    fun `꼬리표를 떼면 여러 건인 경우 중복 선택`() =
        runTest {
            val finder = finder(poi("서울역[공항철도]", "서울 용산구 청파로 378"), poi("서울역[GTX-A]", "서울 중구 통일로 1"))

            val e = assertThrows(DuplicatePoiException::class.java) { kotlinx.coroutines.runBlocking { finder.findPoi("서울역") } }

            assertEquals(listOf("서울역", "서울역"), e.candidates.map { it.poiName })
            assertTrue(e.candidates.all { it.isDuplicate })
        }

    @Test
    fun `꼬리표 규칙이 없는 내비는 완전 일치만`() =
        runTest {
            val found = finder(poi("가게[중식]", "서울 중구 세종대로 1"), tagged = false).findPoi("가게")

            assertTrue(found.isAddressEmpty())
        }

    @Test
    fun `일치 없음은 후보 수와 이름을 로그로 남김`() =
        runTest {
            val found = finder(poi("가게 본점", "서울 중구 세종대로 1"), poi("가게 2호점", "서울 중구 세종대로 2")).findPoi("가게")

            assertTrue(found.isAddressEmpty())
            verify { AnalysisUtil.warn("poi name not matched: name=가게 candidates=2 top=[가게 본점, 가게 2호점]", null) }
        }
}
