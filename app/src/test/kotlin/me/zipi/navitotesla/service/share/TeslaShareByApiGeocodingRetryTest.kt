package me.zipi.navitotesla.service.share

import com.google.firebase.crashlytics.FirebaseCrashlytics
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import me.zipi.navitotesla.model.TeslaApiResponse
import me.zipi.navitotesla.service.share.TeslaShareByApi.Attempt
import me.zipi.navitotesla.util.AnalysisUtil
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class TeslaShareByApiGeocodingRetryTest {
    @Before
    fun setUp() {
        mockkStatic(FirebaseCrashlytics::class)
        every { FirebaseCrashlytics.getInstance() } returns mockk(relaxed = true)
        mockkObject(AnalysisUtil)
        every { AnalysisUtil.report(any()) } returns Unit
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    private fun success() =
        Attempt(
            Response.success(TeslaApiResponse.ObjectType(TeslaApiResponse.Result(result = true))),
            null,
        )

    private fun failure(errorDescription: String): Attempt {
        val body = """{"response":null,"error":"share_failed","error_description":"$errorDescription"}"""
        return Attempt(Response.error(400, body.toResponseBody("application/json".toMediaType())), body)
    }

    private fun geocodingError() = failure("google_geocoding_api_error")

    @Test
    fun `성공이면 재전송 없음`() =
        runTest {
            var calls = 0

            val attempt =
                TeslaShareByApi.withGeocodingRetry {
                    calls++
                    success()
                }

            assertEquals(1, calls)
            assertEquals(0, attempt.retries)
            assertEquals(0L, currentTime)
        }

    @Test
    fun `지오코딩 실패 뒤 성공하면 성공 응답 반환`() =
        runTest {
            val responses = ArrayDeque(listOf(geocodingError(), success()))

            val attempt = TeslaShareByApi.withGeocodingRetry { responses.removeFirst() }

            assertEquals(true, attempt.response.isSuccessful)
            assertEquals(1, attempt.retries)
            assertEquals(1_000L, currentTime)
        }

    @Test
    fun `지오코딩 실패가 계속되면 2회 재전송 후 마지막 실패 반환`() =
        runTest {
            var calls = 0

            val attempt =
                TeslaShareByApi.withGeocodingRetry {
                    calls++
                    geocodingError()
                }

            assertEquals(3, calls)
            assertEquals(2, attempt.retries)
            assertEquals(true, ShareFailure.isGeocodingError(attempt.errorBody))
            assertEquals(4_000L, currentTime)
        }

    @Test
    fun `다른 실패는 재전송 없음`() =
        runTest {
            var calls = 0

            val attempt =
                TeslaShareByApi.withGeocodingRetry {
                    calls++
                    failure("vehicle_unavailable")
                }

            assertEquals(1, calls)
            assertEquals(0, attempt.retries)
        }
}
