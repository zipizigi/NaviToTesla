package me.zipi.navitotesla.service.share

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import me.zipi.navitotesla.model.TeslaApiResponse
import me.zipi.navitotesla.util.maskLongDigits

/** Tesla share 실패 응답에서 뽑은 진단 정보. Crashlytics·Analytics 로 전송됨. */
internal class ShareFailure private constructor(
    /** 한 줄 요약. */
    val summary: String,
    /** 이벤트 파라미터용 짧은 사유. 없으면 빈 문자열. */
    val reason: String,
) {
    companion object {
        private const val EVENT_PARAM_MAX = 100
        private const val FIELD_MAX = 200
        private val WHITESPACE = Regex("\\s+")

        /** Tesla 서버가 주소를 좌표로 바꾸다 실패한 응답. 같은 요청이 나중에는 성공하는 일시 오류. */
        fun isGeocodingError(errorBody: String?): Boolean = errorBody?.contains("google_geocoding_api_error") == true

        fun of(
            httpCode: Int,
            body: TeslaApiResponse.ObjectType<TeslaApiResponse.Result>?,
            errorBody: String?,
        ): ShareFailure {
            val json = parse(errorBody)
            val reason = body?.response?.reason ?: (json?.get("response") as? JsonObject)?.string("reason")
            val error = body?.error ?: json?.string("error")
            val errorDescription = body?.errorDescription ?: json?.string("error_description")
            val hasKnownField = listOf(reason, error, errorDescription).any { !it.isNullOrBlank() }
            val summary =
                listOf(
                    "http" to httpCode.toString(),
                    "result" to body?.response?.result?.toString(),
                    "queued" to body?.response?.queued?.toString(),
                    "reason" to reason,
                    "error" to error,
                    "errorDescription" to errorDescription,
                    // 알려진 필드가 없는 본문(WAF·프록시 HTML, 다른 형태의 JSON)
                    "body" to errorBody?.takeIf { !hasKnownField },
                ).filter { !it.second.isNullOrBlank() }
                    .joinToString(" ") { "${it.first}=${clip(it.second!!)}" }
            val shortReason =
                listOf(reason, error)
                    .firstOrNull { !it.isNullOrBlank() }
                    ?.let(::clip)
                    ?.take(EVENT_PARAM_MAX)
                    .orEmpty()
            return ShareFailure(summary, shortReason)
        }

        private fun parse(errorBody: String?): JsonObject? {
            if (errorBody.isNullOrBlank()) return null
            return try {
                JsonParser.parseString(errorBody) as? JsonObject
            } catch (_: Exception) {
                null
            }
        }

        private fun JsonObject.string(name: String): String? = get(name)?.takeIf { it.isJsonPrimitive }?.asString

        private fun clip(value: String): String =
            value
                .replace(WHITESPACE, " ")
                .maskLongDigits()
                .trim()
                .take(FIELD_MAX)
    }
}
