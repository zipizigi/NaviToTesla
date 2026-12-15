package me.zipi.navitotesla.util

import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Test

class HttpRetryInterceptorDescribeTest {
    @Test
    fun `경로의 숫자 ID 를 가린다`() {
        val request =
            Request
                .Builder()
                .url("https://owner-api.teslamotors.com/api/1/vehicles/1493132499069707/command/share")
                .post("{}".toRequestBody())
                .build()

        assertEquals(
            "POST owner-api.teslamotors.com/api/1/vehicles/*/command/share",
            HttpRetryInterceptor.describe(request),
        )
    }

    @Test
    fun `쿼리의 검색어는 포함하지 않는다`() {
        val request = Request.Builder().url("https://apis.openapi.sk.com/tmap/pois?version=1&searchKeyword=서울역&appKey=secret").build()

        assertEquals("GET apis.openapi.sk.com/tmap/pois", HttpRetryInterceptor.describe(request))
    }
}
