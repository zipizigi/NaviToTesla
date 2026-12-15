package me.zipi.navitotesla.service.poifinder

import me.zipi.navitotesla.exception.DuplicatePoiException
import me.zipi.navitotesla.model.Poi
import me.zipi.navitotesla.util.AnalysisUtil
import java.io.IOException

interface PoiFinder {
    @Throws(DuplicatePoiException::class, IOException::class)
    suspend fun findPoi(
        poiName: String,
        packageName: String = "",
    ): Poi {
        val candidates = listPoiAddress(poiName)
        val poiList =
            candidates
                .filter { it.poiName.equals(poiName, ignoreCase = true) }
                .ifEmpty {
                    candidates
                        .map { it.copy(poiName = it.poiName?.let(::stripNameTag)) }
                        .filter { it.poiName.equals(poiName, ignoreCase = true) }
                }

        return if (poiList.size > 1) {
            throw DuplicatePoiException(poiName, poiList.map { it.copy(isDuplicate = true, packageName = packageName) })
        } else if (poiList.size == 1) {
            poiList[0].copy(packageName = packageName)
        } else {
            val names = candidates.take(5).map { it.poiName }
            AnalysisUtil.warn("poi name not matched: name=$poiName candidates=${candidates.size} top=$names")
            Poi()
        }
    }

    /** 내비 화면 이름에는 없고 검색 API 이름에만 붙는 꼬리표를 뗀 이름. */
    fun stripNameTag(name: String): String = name

    fun parseDestination(notificationText: String): String

    @Throws(IOException::class)
    suspend fun listPoiAddress(poiName: String): List<Poi>

    /** null 이면 처리, 그 외에는 건너뛴 사유. */
    fun ignoreReason(
        notificationTitle: String,
        notificationText: String,
    ): IgnoreReason?

    fun isIgnore(
        notificationTitle: String,
        notificationText: String,
    ): Boolean = ignoreReason(notificationTitle, notificationText) != null

    /** 접근성으로 모아 둔 목적지를 버린다. */
    fun consumeCapturedDestination() {}
}
