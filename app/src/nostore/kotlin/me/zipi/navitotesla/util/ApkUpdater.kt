package me.zipi.navitotesla.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

object ApkUpdater {
    internal const val APK_MIME = "application/vnd.android.package-archive"

    // nostore/res/xml/provider_paths.xml 의 cache-path 와 같은 경로여야 설치 화면에 넘길 수 있음.
    private const val DOWNLOAD_DIR = "update"
    const val UNKNOWN_PROGRESS = -1

    private val client by lazy {
        OkHttpClient
            .Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followSslRedirects(false)
            .build()
    }

    sealed interface State {
        data class Downloading(
            val percent: Int,
        ) : State

        data class Ready(
            val apk: File,
        ) : State

        data object Failed : State
    }

    // 화면이 다시 만들어져도 받던 것을 잃지 않게 화면보다 오래 사는 범위에서 내려받음.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<State?>(null)

    /** 화면(`ApkDownloadDialog`)이 이 값을 보고 진행 창을 그리고 설치 화면을 띄움. */
    val state: StateFlow<State?> = _state.asStateFlow()
    private var job: Job? = null

    fun start(
        context: Context,
        apkUrl: String,
    ) {
        if (_state.value != null) return
        _state.value = State.Downloading(UNKNOWN_PROGRESS)
        job =
            scope.launch {
                try {
                    // 취소한 뒤에 도착한 진행률이 진행 창을 되살리지 않게 받는 중일 때만 반영.
                    val apk =
                        fetch(context, client, apkUrl) { percent ->
                            _state.update { if (it is State.Downloading) State.Downloading(percent) else it }
                        }
                    _state.value = State.Ready(apk)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AnalysisUtil.warn("apk update failed", e)
                    AnalysisUtil.recordException(e, "update: download apk")
                    _state.value = State.Failed
                }
            }
    }

    fun cancel() {
        job?.cancel()
        clear()
    }

    /** 설치 화면을 띄웠거나 실패를 알린 뒤 호출. */
    fun clear() {
        job = null
        _state.value = null
    }

    internal suspend fun fetch(
        context: Context,
        client: OkHttpClient,
        apkUrl: String,
        onProgress: (Int) -> Unit,
    ): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, DOWNLOAD_DIR)
            dir.deleteRecursively()
            dir.mkdirs()
            val apk = File(dir, "update.apk")
            try {
                download(client, apkUrl, apk, onProgress)
                // 릴리스에는 다른 패키지의 apk 도 함께 올라감.
                if (!isOwnPackage(context, apk)) throw IOException("downloaded apk is not this app")
            } catch (e: Exception) {
                apk.delete()
                throw e
            }
            apk
        }

    internal suspend fun download(
        client: OkHttpClient,
        url: String,
        target: File,
        onProgress: (Int) -> Unit,
    ) = withContext(Dispatchers.IO) {
        if (!url.startsWith("https://")) throw IOException("apk url is not https")
        val call = client.newCall(Request.Builder().url(url).build())
        // 취소되면 막혀 있는 읽기를 끊음.
        val canceller =
            launch {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) throw IOException("apk download http=${response.code}")
                val total = response.body.contentLength()
                response.body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        var lastPercent = -1
                        while (true) {
                            // 이미 받아 둔 버퍼를 읽는 동안에는 연결을 끊어도 읽기가 이어짐.
                            ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            done += read
                            if (total > 0) {
                                val percent = (done * 100 / total).toInt()
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    onProgress(percent)
                                }
                            }
                        }
                    }
                }
            }
        } finally {
            canceller.cancel()
        }
    }

    internal fun isOwnPackage(
        context: Context,
        apk: File,
    ): Boolean = context.packageManager.getPackageArchiveInfo(apk.path, 0)?.packageName == context.packageName

    internal fun installIntent(
        context: Context,
        apk: File,
    ): Intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(FileProvider.getUriForFile(context, "${context.packageName}.provider", apk), APK_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
}
