package me.zipi.navitotesla.util

import android.app.Application
import android.content.Intent
import android.content.pm.PackageInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import me.zipi.navitotesla.TestApplication
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApplication::class)
class ApkUpdaterTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val url = "https://example.com/app.apk"

    private fun clientReturning(
        code: Int,
        body: ByteArray,
    ) = clientReturning(code, body.toResponseBody())

    private fun clientReturning(
        code: Int,
        body: ResponseBody,
    ) = OkHttpClient
        .Builder()
        .addInterceptor { chain ->
            Response
                .Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("")
                .body(body)
                .build()
        }.build()

    private fun registerArchive(
        apk: File,
        packageName: String,
    ) {
        shadowOf(app.packageManager).setPackageArchiveInfo(apk.path, PackageInfo().apply { this.packageName = packageName })
    }

    @Test
    fun `내려받은 내용을 파일에 쓰고 진행률을 100 까지 알린다`() =
        runTest {
            val body = ByteArray(200_000) { it.toByte() }
            val target = tmp.newFile()
            val progress = mutableListOf<Int>()

            ApkUpdater.download(clientReturning(200, body), url, target) { progress += it }

            assertArrayEquals(body, target.readBytes())
            assertEquals(100, progress.last())
            assertEquals(progress.sorted(), progress)
        }

    @Test
    fun `취소되면 남은 내용을 더 받지 않는다`() =
        runTest {
            val total = 1_000_000L
            lateinit var job: Job
            val body =
                object : ResponseBody() {
                    override fun contentLength() = total

                    override fun contentType() = null

                    override fun source(): BufferedSource =
                        object : Source {
                            private var sent = 0L

                            override fun read(
                                sink: Buffer,
                                byteCount: Long,
                            ): Long {
                                if (sent >= total) return -1
                                if (sent >= total / 10) job.cancel()
                                val size = minOf(byteCount, 8192L, total - sent)
                                sink.write(ByteArray(size.toInt()))
                                sent += size
                                return size
                            }

                            override fun timeout() = Timeout.NONE

                            override fun close() = Unit
                        }.buffer()
                }
            val target = tmp.newFile()

            job = launch { ApkUpdater.download(clientReturning(200, body), url, target) {} }
            job.join()

            assertTrue(job.isCancelled)
            assertTrue(target.length() < total)
        }

    @Test
    fun `응답이 실패면 예외를 던진다`() {
        assertThrows(IOException::class.java) {
            runTest { ApkUpdater.download(clientReturning(404, ByteArray(0)), url, tmp.newFile()) {} }
        }
    }

    @Test
    fun `https 가 아닌 주소는 받지 않는다`() {
        assertThrows(IOException::class.java) {
            runTest { ApkUpdater.download(clientReturning(200, ByteArray(1)), "http://example.com/app.apk", tmp.newFile()) {} }
        }
    }

    @Test
    fun `다른 패키지의 apk 는 지우고 실패로 처리한다`() {
        val expected = File(app.cacheDir, "update/update.apk")
        registerArchive(expected, "com.example.other")

        assertThrows(IOException::class.java) {
            runTest { ApkUpdater.fetch(app, clientReturning(200, ByteArray(10)), url) {} }
        }
        assertFalse(expected.exists())
    }

    @Test
    fun `같은 패키지의 apk 는 설치 화면에 넘길 수 있는 주소로 바뀐다`() =
        runTest {
            registerArchive(File(app.cacheDir, "update/update.apk"), app.packageName)

            val apk = ApkUpdater.fetch(app, clientReturning(200, ByteArray(10)), url) {}
            val intent = ApkUpdater.installIntent(app, apk)

            assertEquals(Intent.ACTION_VIEW, intent.action)
            assertEquals("application/vnd.android.package-archive", intent.type)
            assertEquals("content", intent.data?.scheme)
            assertEquals("${app.packageName}.provider", intent.data?.authority)
            assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        }
}
