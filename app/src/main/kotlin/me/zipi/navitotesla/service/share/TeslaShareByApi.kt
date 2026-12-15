package me.zipi.navitotesla.service.share

import android.content.Context
import kotlinx.coroutines.delay
import me.zipi.navitotesla.AppRepository
import me.zipi.navitotesla.BuildConfig
import me.zipi.navitotesla.R
import me.zipi.navitotesla.exception.ForbiddenException
import me.zipi.navitotesla.model.SendPayload
import me.zipi.navitotesla.model.ShareRequest
import me.zipi.navitotesla.model.TeslaApiResponse
import me.zipi.navitotesla.util.AnalysisUtil
import me.zipi.navitotesla.util.ResponseCloser
import retrofit2.Response
import java.io.IOException

class TeslaShareByApi(
    context: Context,
    private val vehicleId: Long,
    private val packageName: String?,
) : TeslaShareBase(context),
    TeslaShare {
    @Throws(IOException::class)
    override suspend fun share(payload: SendPayload) {
        if (BuildConfig.DEBUG) {
            AnalysisUtil.makeToast(
                context = context,
                text = "[DEBUG] 목적지 전송 By api Skip\n${payload.sendText}",
            )
            delay(500)
            return
        }
        AnalysisUtil.log("share using tesla api share")
        val teslaApi = AppRepository.getInstance().teslaApi

        val attempt =
            withGeocodingRetry {
                val response = teslaApi.share(vehicleId, ShareRequest(payload.sendText))
                // errorBody 는 한 번만 읽을 수 있음.
                Attempt(response, response.errorBody()?.string())
            }
        val response = attempt.response
        val errorBody = attempt.errorBody
        if (attempt.retries > 0) {
            AnalysisUtil.logEvent(
                "share_by_api_geocoding_retry",
                eventParam(packageName, payload).apply {
                    putString("retries", attempt.retries.toString())
                    putString("recovered", (!ShareFailure.isGeocodingError(errorBody)).toString())
                },
            )
        }

        val result = response.body().takeIf { response.isSuccessful }
        if (result != null && result.error == null && (result.response?.result == true)) {
            AnalysisUtil.makeToast(
                context = context,
                text = context.getString(R.string.sendDestinationSuccess) + "\n" + payload.displayText,
            )
            AnalysisUtil.log("send_success")
            AnalysisUtil.logEvent("share_by_api_success", eventParam(packageName, payload))
        } else {
            val failure = ShareFailure.of(response.code(), result, errorBody)
            AnalysisUtil.warn(response.toString())
            AnalysisUtil.makeToast(
                context = context,
                text = context.getString(R.string.sendDestinationFail) + (result?.errorDescription ?: ""),
                level = AnalysisUtil.ToastLevel.WARN,
            )
            AnalysisUtil.report("send_fail ${failure.summary} mode=${payload.mode} viaUrl=${payload.viaUrl}")
            if (!errorBody.isNullOrEmpty()) {
                AnalysisUtil.warn("Http error response: $errorBody")
            }
            AnalysisUtil.logEvent(
                "share_by_api_fail",
                eventParam(packageName, payload).apply {
                    putString("http", response.code().toString())
                    putString("reason", failure.reason)
                },
            )
            ResponseCloser.closeAll(response)
            // 기록은 호출부 한 곳에서.
            throw if (response.code() == 401) {
                ForbiddenException(401, failure.summary)
            } else {
                RuntimeException("Send address fail ${failure.summary}")
            }
        }
        ResponseCloser.closeAll(response)
    }

    internal data class Attempt(
        val response: Response<TeslaApiResponse.ObjectType<TeslaApiResponse.Result>>,
        val errorBody: String?,
        val retries: Int = 0,
    )

    companion object {
        private val GEOCODING_RETRY_DELAYS_MS = listOf(1_000L, 3_000L)

        internal suspend fun withGeocodingRetry(request: suspend () -> Attempt): Attempt {
            var attempt = request()
            var retries = 0
            for (delayMs in GEOCODING_RETRY_DELAYS_MS) {
                if (!ShareFailure.isGeocodingError(attempt.errorBody)) break
                AnalysisUtil.report("send_fail http=${attempt.response.code()} geocoding error, retry in ${delayMs}ms")
                ResponseCloser.closeAll(attempt.response)
                delay(delayMs)
                attempt = request()
                retries++
            }
            return attempt.copy(retries = retries)
        }
    }
}
