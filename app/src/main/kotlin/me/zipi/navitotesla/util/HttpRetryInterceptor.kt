package me.zipi.navitotesla.util

import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale

class HttpRetryInterceptor(
    private val maxRetryCount: Int = 0,
) : Interceptor {
    internal companion object {
        private const val MAX_SLEEP_MS = 2_000L

        // 시간이 지나면 풀리는 4xx. 나머지 4xx 는 재시도로 결과가 바뀌지 않음.
        private val RETRYABLE_4XX = setOf(408, 425, 429)

        /** Crashlytics 로 전송됨. 쿼리(검색어) 제외, 경로의 숫자 ID 마스킹. */
        fun describe(request: Request): String = "${request.method} ${request.url.host}${request.url.encodedPath.maskLongDigits()}"
    }

    private fun sleep(
        retry: Int,
        chain: Interceptor.Chain,
    ) {
        try {
            val sleep = if (retry <= 0) 0L else (300L shl (retry - 1)).coerceAtMost(MAX_SLEEP_MS)
            if (sleep > 0) {
                Thread.sleep(sleep)
                AnalysisUtil.log(
                    "retry http request #" + retry + " - " + chain.request().url.toUrl().path,
                )
                AnalysisUtil.info(String.format(Locale.getDefault(), "retry sleep... %dms", sleep))
            }
        } catch (_: Exception) {
        }
    }

    @Throws(IOException::class)
    override fun intercept(chain: Interceptor.Chain): Response {
        var response: Response? = null
        var retry = 0
        var isSuccess: Boolean
        while (true) {
            sleep(retry, chain)
            try {
                response = proceed(chain, "#$retry", reportSuccess = retry > 0)
                isSuccess = response.isSuccessful
            } catch (_: UnknownHostException) {
                isSuccess = false
            } catch (_: SocketTimeoutException) {
                isSuccess = false
            }
            if (isSuccess) {
                break
            } else if (response != null && response.code in 400..499 && response.code !in RETRYABLE_4XX) {
                break
            } else if (retry >= maxRetryCount) {
                if (response == null) {
                    response = proceed(chain, "final", reportSuccess = true)
                }
                break
            } else {
                if (response != null) {
                    response.close()
                    response = null
                }
                retry++
            }
        }
        return response!!
    }

    /** 실패(비 2xx·예외)한 시도와 재시도 끝의 성공을 Crashlytics 로그로 남김. */
    @Throws(IOException::class)
    private fun proceed(
        chain: Interceptor.Chain,
        attempt: String,
        reportSuccess: Boolean,
    ): Response {
        val startedAt = System.currentTimeMillis()

        fun report(outcome: Any) =
            AnalysisUtil.report("http ${describe(chain.request())} $attempt -> $outcome ${System.currentTimeMillis() - startedAt}ms")
        try {
            val response = chain.proceed(chain.request())
            if (reportSuccess || !response.isSuccessful) report(response.code)
            return response
        } catch (e: IOException) {
            report(e.javaClass.simpleName)
            throw e
        }
    }
}
