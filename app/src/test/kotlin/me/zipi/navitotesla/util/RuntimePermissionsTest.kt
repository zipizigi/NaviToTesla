package me.zipi.navitotesla.util

import android.Manifest
import android.app.Application
import android.os.Build
import me.zipi.navitotesla.TestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    private val notification = listOf(Manifest.permission.POST_NOTIFICATIONS)

    @Test
    fun `Android 13 부터 알림 권한을 묻고 그 아래에서는 묻지 않는다`() {
        val prompt = RuntimePermissions.firstRunPrompt(Build.VERSION_CODES.TIRAMISU)

        assertEquals(notification, prompt?.permissions)
        assertEquals("denyNotificationPermission", prompt?.denyKey)
        assertNull(RuntimePermissions.firstRunPrompt(Build.VERSION_CODES.S_V2))
    }

    @Test
    fun `허용되지 않은 권한만 요청 대상이 된다`() {
        val permissions = notification + Manifest.permission.BLUETOOTH_CONNECT
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)

        assertEquals(notification, RuntimePermissions.missing(app, permissions))
    }

    @Test
    fun `모두 허용됐으면 요청할 것이 없다`() {
        shadowOf(app).grantPermissions(*notification.toTypedArray())

        assertEquals(emptyList<String>(), RuntimePermissions.missing(app, notification))
    }
}
