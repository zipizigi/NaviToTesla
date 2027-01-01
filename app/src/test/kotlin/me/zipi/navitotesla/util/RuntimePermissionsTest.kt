package me.zipi.navitotesla.util

import android.Manifest
import android.app.Application
import android.os.Build
import me.zipi.navitotesla.TestApplication
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = TestApplication::class)
class RuntimePermissionsTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val storage = RuntimePermissions.storagePermissions

    private fun declare(vararg permissions: String) {
        RuntimePermissions.resetCacheForTest()
        shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).requestedPermissions = arrayOf(*permissions)
    }

    @Test
    fun `Android 12 이하는 저장소 권한을 Android 13 부터는 알림 권한을 묻는다`() {
        val old = RuntimePermissions.firstRunPrompt(Build.VERSION_CODES.S_V2)
        val new = RuntimePermissions.firstRunPrompt(Build.VERSION_CODES.TIRAMISU)

        assertEquals(storage, old.permissions)
        assertEquals("denyFilePermission", old.denyKey)
        assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), new.permissions)
        assertEquals("denyNotificationPermission", new.denyKey)
    }

    @Test
    fun `매니페스트에 없는 권한은 요청 대상에서 빠진다`() {
        declare(Manifest.permission.INTERNET)

        assertEquals(emptyList<String>(), RuntimePermissions.missing(app, storage))
    }

    @Test
    fun `선언됐고 허용되지 않은 권한만 요청 대상이 된다`() {
        declare(*storage.toTypedArray())
        shadowOf(app).grantPermissions(Manifest.permission.READ_EXTERNAL_STORAGE)

        assertEquals(listOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), RuntimePermissions.missing(app, storage))
    }

    @Test
    fun `모두 허용됐으면 요청할 것이 없다`() {
        declare(*storage.toTypedArray())
        shadowOf(app).grantPermissions(*storage.toTypedArray())

        assertEquals(emptyList<String>(), RuntimePermissions.missing(app, storage))
    }
}
