package me.zipi.navitotesla.util

import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import androidx.appcompat.app.AlertDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zipi.navitotesla.BuildConfig
import me.zipi.navitotesla.R
import me.zipi.navitotesla.api.GithubApi
import me.zipi.navitotesla.model.Github.Release
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import kotlin.math.abs

object AppUpdaterUtil {
    private val githubApi =
        Retrofit
            .Builder()
            .baseUrl("https://api.github.com")
            .addConverterFactory(GsonConverterFactory.create())
            .client(
                OkHttpClient
                    .Builder()
                    .connectTimeout(60, TimeUnit.SECONDS)
                    .readTimeout(60, TimeUnit.SECONDS)
                    .addInterceptor(HttpRetryInterceptor(3))
                    .build(),
            ).build()
            .create(GithubApi::class.java)
    private var dialogLastCheck = 0L

    fun clearDoNotShow() {
        CoroutineScope(Dispatchers.IO).launch {
            PreferencesUtil.remove("updateDoNotShow")
        }
    }

    private fun doNotShow() {
        CoroutineScope(Dispatchers.IO).launch {
            val until = System.currentTimeMillis() + 7 * 24 * 60 * 60 * 1000L
            PreferencesUtil.put("updateDoNotShow", until)
        }
    }

    internal suspend fun isDoNotShow(): Boolean {
        val until = PreferencesUtil.getLong("updateDoNotShow", 0L)
        return System.currentTimeMillis() - until < 0
    }

    suspend fun dialog(
        activity: Activity?,
        isForce: Boolean,
    ) = withContext(Dispatchers.Main) {
        try {
            if (activity == null) {
                return@withContext
            }
            if (BuildConfig.DEBUG) {
                return@withContext
            }

            if (!isForce && (abs(System.currentTimeMillis() - dialogLastCheck) < 5 * 60 * 1000 || isDoNotShow())) {
                return@withContext
            }
            dialogLastCheck = System.currentTimeMillis()
            if (isUpdateAvailable(activity)) {
                try {
                    var release: Release? = null
                    val response =
                        githubApi.getReleases(
                            RemoteConfigUtil.getString("repoOwner"),
                            RemoteConfigUtil.getString("repoName"),
                        )

                    if (response.code() == 403) {
                        AnalysisUtil.report("github api rate limit exceed")
                    } else if (!response.isSuccessful || response.body() == null) {
                        AnalysisUtil.warn("github api call fail. Http code: " + response.code())
                        response.errorBody()?.string()?.let {
                            AnalysisUtil.warn(it)
                            AnalysisUtil.recordException(
                                RuntimeException("github releases api fail http=${response.code()}"),
                                "update: list releases",
                            )
                        }
                    } else {
                        release = response.body()?.firstOrNull { it.isPreRelease != true }
                    }
                    val releaseDescription =
                        release?.let { "${it.tagName}\n${extractDescription(it.body)}" }.orEmpty()

                    AlertDialog
                        .Builder(
                            activity,
                        ).setCancelable(true)
                        .setTitle(activity.getString(R.string.existsUpdate))
                        .setMessage(releaseDescription)
                        .setPositiveButton(activity.getString(R.string.update)) { _: DialogInterface?, _: Int ->
                            startUpdate(activity, release)
                        }.setNeutralButton(activity.getString(R.string.ignoreUpdate)) { _: DialogInterface?, _: Int ->
                            AlertDialog
                                .Builder(
                                    activity,
                                ).setTitle(activity.getString(R.string.guide))
                                .setMessage(activity.getString(R.string.guideIgnoreUpdate))
                                .setCancelable(false)
                                .setPositiveButton(activity.getString(R.string.confirm)) { _: DialogInterface?, _: Int ->
                                    doNotShow()
                                }.show()
                        }.setNegativeButton(activity.getString(R.string.close)) { _: DialogInterface?, _: Int -> }
                        .show()

                    ResponseCloser.closeAll(response)
                } catch (e: Exception) {
                    AnalysisUtil.warn("error update dialog show", e)
                    AnalysisUtil.recordException(e, "update: show dialog")
                }
            }
        } catch (e: NullPointerException) {
            AnalysisUtil.warn("activity is null", e)
        }
    }

    private fun startUpdate(
        activity: Activity,
        release: Release?,
    ) {
        try {
            AnalysisUtil.log("Start update app")
            UpdateChannel.startUpdate(activity, release)
            clearDoNotShow()
        } catch (e: Exception) {
            AnalysisUtil.warn("fail update", e)
            AnalysisUtil.recordException(e, "update: start buildMode=${BuildConfig.BUILD_MODE}")
        }
    }

    internal fun latestReleaseUrl(): String =
        String.format(
            "https://github.com/%s/%s/releases/latest",
            RemoteConfigUtil.getString("repoOwner"),
            RemoteConfigUtil.getString("repoName"),
        )

    private suspend fun getLatestVersion(): String =
        withContext(Dispatchers.IO) {
            try {
                val con = URL(latestReleaseUrl()).openConnection() as HttpURLConnection
                con.instanceFollowRedirects = false
                con.connect()
                if (con.responseCode == 302 || con.responseCode == 304) {
                    val location = con.getHeaderField("Location")
                    return@withContext location
                        .split("/".toRegex())
                        .dropLastWhile { it.isEmpty() }
                        .toTypedArray()[
                        location
                            .split("/".toRegex())
                            .dropLastWhile { it.isEmpty() }
                            .toTypedArray()
                            .size - 1,
                    ]
                }
            } catch (e: Exception) {
                AnalysisUtil.warn("getLatestVersion fail", e)
                AnalysisUtil.recordException(e, "update: get latest version")
            }
            return@withContext "1.0"
        }

    fun getCurrentVersion(context: Context?): String {
        var version = "1.0"
        if (context == null || context.packageManager == null) {
            return version
        }
        try {
            version = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
        } catch (e: Exception) {
            AnalysisUtil.recordException(e, "update: get current version")
        }
        return version
    }

    suspend fun isUpdateAvailable(context: Context?): Boolean {
        val latestVersion = getLatestVersion()
        if (latestVersion == "1.0") return false
        val currentVersion = getCurrentVersion(context)
        return compareVersion(currentVersion, latestVersion) < 0
    }

    internal fun compareVersion(
        a: String,
        b: String,
    ): Int {
        val ap = parseVersion(a)
        val bp = parseVersion(b)
        for (i in 0 until maxOf(ap.size, bp.size)) {
            val l = ap.getOrNull(i) ?: 0
            val r = bp.getOrNull(i) ?: 0
            if (l != r) return l.compareTo(r)
        }
        return 0
    }

    private fun parseVersion(v: String): List<Int> = v.split(Regex("[.-]")).mapNotNull { it.toIntOrNull() }

    private val HTML_COMMENT_REGEX = Regex("(?s)<!--.*?-->")
    private const val AUTO_NOTES_MARKER = "## What's Changed"

    /**
     * GitHub 릴리즈 본문에서 사용자 description 만 추려낸다.
     * - HTML 주석 블록(`<!-- ... -->`) 제거 (신규 워크플로가 자동 노트를 여기 감싸 둠)
     * - 그래도 남아있는 자동 생성 마커(`## What's Changed` 이후) 잘라냄 (구버전 릴리즈 호환)
     */
    internal fun extractDescription(body: String?): String {
        if (body == null) return ""
        val withoutComments = body.replace(HTML_COMMENT_REGEX, "")
        return withoutComments.substringBefore(AUTO_NOTES_MARKER).trim()
    }
}
