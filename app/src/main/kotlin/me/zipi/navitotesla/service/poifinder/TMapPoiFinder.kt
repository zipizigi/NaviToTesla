package me.zipi.navitotesla.service.poifinder

import me.zipi.navitotesla.api.TMapApi
import me.zipi.navitotesla.model.Poi
import me.zipi.navitotesla.util.AnalysisUtil
import me.zipi.navitotesla.util.HttpRetryInterceptor
import me.zipi.navitotesla.util.RemoteConfigUtil
import me.zipi.navitotesla.util.ResponseCloser
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit

class TMapPoiFinder : PoiFinder {
    override fun parseDestination(notificationText: String): String {
        /*
            안심주행
            출발지 > 목적지
            출발지 > 경유지 > 목적지
            출발지 > 경유지1 > 경유지2 > 목적지
         */
        return notificationText
            .split(">")
            .lastOrNull { it.isNotBlank() }
            ?.trim() ?: notificationText.trim()
    }

    @Throws(IOException::class)
    override suspend fun listPoiAddress(poiName: String): List<Poi> {
        val listPoi = mutableListOf<Poi>()
        val response = tMapApi.search(poiName)
        if (!response.isSuccessful || response.body() == null) {
            AnalysisUtil.report("Tmap api error http=${response.code()}")
            AnalysisUtil.warn("Tmap api error: " + response.errorBody()?.string().orEmpty())
        }
        if (response.isSuccessful && response.body()?.searchPoiInfo != null) {
            for (item in response.body()!!.searchPoiInfo!!.pois.poi) {
                val poi =
                    Poi(
                        poiName = item.name,
                        roadAddress = item.getRoadAddress(),
                        address = item.address,
                        longitude = item.longitude,
                        latitude = item.latitude,
                    )

                listPoi.add(poi)
            }
        }
        ResponseCloser.closeAll(response)
        return listPoi
    }

    override fun stripNameTag(name: String): String = name.replace(NAME_TAG, "").trimEnd()

    override fun ignoreReason(
        notificationTitle: String,
        notificationText: String,
    ): IgnoreReason? =
        when {
            notificationText == "안심주행" -> IgnoreReason.SAFE_TITLE
            notificationTitle != "경로주행" -> IgnoreReason.TITLE_MISMATCH
            else -> null
        }

    companion object {
        // 오픈 API 는 일부 POI 이름 끝에 업종·노선을 붙임: "가게[중식]", "서울역[공항철도]", "휴게소[경부선]"
        private val NAME_TAG = Regex("\\[[^\\[\\]]+\\]$")

        private val tMapApi =
            Retrofit
                .Builder()
                .baseUrl("https://apis.openapi.sk.com")
                .addConverterFactory(GsonConverterFactory.create())
                .client(
                    OkHttpClient
                        .Builder()
                        .connectTimeout(120, TimeUnit.SECONDS)
                        .readTimeout(120, TimeUnit.SECONDS)
                        .addInterceptor(
                            Interceptor { chain: Interceptor.Chain ->
                                val request =
                                    chain
                                        .request()
                                        .newBuilder()
                                        .url(
                                            chain
                                                .request()
                                                .url
                                                .newBuilder()
                                                .addQueryParameter("version", "1")
                                                .addQueryParameter(
                                                    "appKey",
                                                    RemoteConfigUtil.getString("tmapApiKey"),
                                                ).build(),
                                        ).build()
                                chain.proceed(request)
                            },
                        ).addInterceptor(HttpRetryInterceptor(3))
                        .build(),
                ).build()
                .create(TMapApi::class.java)
    }
}
