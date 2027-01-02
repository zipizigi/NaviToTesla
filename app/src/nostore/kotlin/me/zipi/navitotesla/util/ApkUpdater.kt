package me.zipi.navitotesla.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zipi.navitotesla.R
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

object ApkUpdater {
    internal const val APK_MIME = "application/vnd.android.package-archive"

    // nostore/res/xml/provider_paths.xml 의 cache-path 와 같은 경로여야 설치 화면에 넘길 수 있음.
    private const val DOWNLOAD_DIR = "update"
    private const val UNKNOWN_PROGRESS = -1

    private val client by lazy {
        OkHttpClient
            .Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followSslRedirects(false)
            .build()
    }

    // 화면이 다시 만들어져도 받던 것을 잃지 않게 화면보다 오래 사는 범위에서 내려받음. 아래 상태는 메인 스레드에서만 다룸.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val progress = MutableStateFlow(UNKNOWN_PROGRESS)
    private var pending: Deferred<File>? = null
    private var dialog: AlertDialog? = null

    fun start(
        activity: Activity,
        apkUrl: String,
    ) {
        if (pending == null) {
            progress.value = UNKNOWN_PROGRESS
            val context = activity.applicationContext
            pending = scope.async { fetch(context, client, apkUrl) { progress.value = it } }
        }
        attach(activity)
    }

    /** 화면이 다시 만들어졌거나 앱으로 돌아왔을 때 받던 업데이트를 이어서 보여 줌. */
    fun resume(activity: Activity) {
        if (pending != null) attach(activity)
    }

    private fun attach(activity: Activity) {
        val owner = activity as? LifecycleOwner ?: return
        val task = pending ?: return
        if (dialog != null) return
        val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val padding = (24 * activity.resources.displayMetrics.density).toInt()
        val shown =
            AlertDialog
                .Builder(activity)
                .setTitle(R.string.updateDownloading)
                .setView(
                    FrameLayout(activity).apply {
                        setPadding(padding, padding, padding, 0)
                        addView(bar)
                    },
                ).setCancelable(false)
                .setNegativeButton(R.string.cancel) { _, _ -> cancel(task) }
                .show()
        dialog = shown

        fun close() {
            shown.dismiss()
            if (dialog === shown) dialog = null
        }
        // 화면이 사라진 뒤에 닫으면 창이 이미 없어 예외가 나므로 destroy 시점에 닫음.
        val observer =
            object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    close()
                    if (!activity.isChangingConfigurations) cancel(task)
                }
            }
        owner.lifecycle.addObserver(observer)
        owner.lifecycleScope.launch {
            val progressJob =
                launch {
                    progress.collect { percent ->
                        bar.isIndeterminate = percent == UNKNOWN_PROGRESS
                        bar.progress = percent
                    }
                }
            try {
                val apk = task.await()
                // 백그라운드에서는 설치 화면을 띄울 수 없으므로 앱으로 돌아올 때까지 기다림.
                owner.withResumed { activity.startActivity(installIntent(activity, apk)) }
                finish(task)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                finish(task)
                AnalysisUtil.warn("apk update failed", e)
                AnalysisUtil.recordException(e, "update: download apk")
                Toast.makeText(activity, R.string.updateDownloadFailed, Toast.LENGTH_LONG).show()
            } finally {
                progressJob.cancel()
                owner.lifecycle.removeObserver(observer)
                close()
            }
        }
    }

    private fun cancel(task: Deferred<File>) {
        task.cancel()
        finish(task)
    }

    private fun finish(task: Deferred<File>) {
        if (pending === task) pending = null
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
