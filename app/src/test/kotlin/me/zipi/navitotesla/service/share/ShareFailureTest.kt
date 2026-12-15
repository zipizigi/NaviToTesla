package me.zipi.navitotesla.service.share

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import me.zipi.navitotesla.model.TeslaApiResponse
import org.junit.Assert.assertEquals
import org.junit.Test

class ShareFailureTest {
    private fun body(json: String): TeslaApiResponse.ObjectType<TeslaApiResponse.Result> =
        Gson().fromJson(json, object : TypeToken<TeslaApiResponse.ObjectType<TeslaApiResponse.Result>>() {}.type)

    @Test
    fun `200 result false 는 reason 을 담는다`() {
        val body = body("""{"response":{"result":false,"reason":"could_not_wake_buses"}}""")

        assertEquals("http=200 result=false reason=could_not_wake_buses", ShareFailure.of(200, body, null).summary)
        assertEquals("could_not_wake_buses", ShareFailure.of(200, body, null).reason)
    }

    @Test
    fun `성공 응답의 reason 도 파싱된다`() {
        val body = body("""{"response":{"reason":"","result":true}}""")

        assertEquals("", body.response?.reason)
        assertEquals(true, body.response?.result)
    }

    @Test
    fun `4xx 는 에러 본문의 error 를 담는다`() {
        val errorBody = """{"response":null,"error":"vehicle unavailable: {:error=>\"vehicle unavailable:\"}","error_description":""}"""

        assertEquals(
            """http=408 error=vehicle unavailable: {:error=>"vehicle unavailable:"}""",
            ShareFailure.of(408, null, errorBody).summary,
        )
        assertEquals("""vehicle unavailable: {:error=>"vehicle unavailable:"}""", ShareFailure.of(408, null, errorBody).reason)
    }

    @Test
    fun `JSON 이 아닌 본문은 공백을 접고 잘라 담는다`() {
        val errorBody = "<html>\n  <body>Access Denied</body>\n</html>" + "x".repeat(500)

        val failure = ShareFailure.of(403, null, errorBody)

        val collapsed = "<html> <body>Access Denied</body> </html>" + "x".repeat(500)
        assertEquals("http=403 body=" + collapsed.take(200), failure.summary)
        assertEquals("", failure.reason)
    }

    @Test
    fun `알려진 필드가 없는 JSON 은 본문을 담는다`() {
        val errorBody = """{"message":"Too Many Requests"}"""

        assertEquals("""http=429 body={"message":"Too Many Requests"}""", ShareFailure.of(429, null, errorBody).summary)
    }

    @Test
    fun `긴 숫자열은 가린다`() {
        val errorBody = """{"response":null,"error":"vehicle 1493132499069707 not found","error_description":""}"""

        assertEquals("http=404 error=vehicle * not found", ShareFailure.of(404, null, errorBody).summary)
    }

    @Test
    fun `본문이 없으면 http 코드만 남는다`() {
        assertEquals("http=500", ShareFailure.of(500, null, null).summary)
        assertEquals("http=500", ShareFailure.of(500, null, "").summary)
    }

    @Test
    fun `지오코딩 실패 응답 요약과 판별`() {
        val errorBody = """{"response":null,"error":"share_failed","error_description":"google_geocoding_api_error"}"""

        assertEquals(
            "http=400 error=share_failed errorDescription=google_geocoding_api_error",
            ShareFailure.of(400, null, errorBody).summary,
        )
        assertEquals(true, ShareFailure.isGeocodingError(errorBody))
        assertEquals(false, ShareFailure.isGeocodingError("""{"response":null,"error":"vehicle unavailable","error_description":""}"""))
        assertEquals(false, ShareFailure.isGeocodingError(null))
    }
}
