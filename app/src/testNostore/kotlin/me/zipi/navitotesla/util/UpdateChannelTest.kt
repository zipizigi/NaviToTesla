package me.zipi.navitotesla.util

import me.zipi.navitotesla.model.Github.Asset
import me.zipi.navitotesla.model.Github.Release
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateChannelTest {
    private val apkType = "application/vnd.android.package-archive"

    private fun asset(
        name: String,
        type: String = apkType,
    ) = Asset(name = name, contentType = type, downloadUrl = "https://example.com/$name")

    @Test
    fun `다른 flavor 의 apk 가 앞에 있어도 nostore apk 를 고른다`() {
        val release =
            Release(assets = listOf(asset("app.aab", "application/octet-stream"), asset("app_playstore.apk"), asset("app_nostore.apk")))

        assertEquals("https://example.com/app_nostore.apk", UpdateChannel.pickApkUrl(release))
    }

    @Test
    fun `이름으로 가릴 수 없으면 첫 apk 를 고른다`() {
        val release = Release(assets = listOf(asset("app.aab", "application/octet-stream"), asset("app.apk")))

        assertEquals("https://example.com/app.apk", UpdateChannel.pickApkUrl(release))
    }

    @Test
    fun `apk 가 없으면 고르지 않는다`() {
        assertNull(UpdateChannel.pickApkUrl(Release(assets = listOf(asset("app.aab", "application/octet-stream")))))
        assertNull(UpdateChannel.pickApkUrl(null))
    }
}
