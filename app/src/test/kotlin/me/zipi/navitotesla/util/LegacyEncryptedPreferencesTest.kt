package me.zipi.navitotesla.util

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import me.zipi.navitotesla.TestApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.security.KeyStoreException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = TestApplication::class)
class LegacyEncryptedPreferencesTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val legacy: SharedPreferences = context.getSharedPreferences("legacy-test", Context.MODE_PRIVATE)
    private val target: SharedPreferences = context.getSharedPreferences("target-test", Context.MODE_PRIVATE)
    private var deleted = 0

    @Before
    fun setUp() {
        mockkObject(AnalysisUtil)
        every { AnalysisUtil.recordException(any(), any()) } returns Unit
    }

    @After
    fun tearDown() = unmockkAll()

    private fun migrate(
        openTarget: () -> SharedPreferences = { target },
        openLegacy: () -> SharedPreferences = { legacy },
    ) = LegacyEncryptedPreferences.openMigrated(openTarget, openLegacy) { deleted++ }

    @Test
    fun `옛 값을 모두 옮기고 옛 저장소를 지운다`() {
        legacy
            .edit()
            .putString("refreshToken", "token")
            .putBoolean("appEnabled", false)
            .putLong("tokenUpdated", 42L)
            .putStringSet("set", setOf("a"))
            .commit()

        val opened = migrate()

        assertSame(target, opened)
        assertEquals(legacy.all, target.all)
        assertEquals(1, deleted)
    }

    @Test
    fun `새 저장소에 값이 있으면 옛 저장소를 열지 않고 지운다`() {
        target.edit().putString("shareMode", "app").commit()

        val opened = migrate(openLegacy = { throw KeyStoreException("legacy master key is gone") })

        assertSame(target, opened)
        assertEquals("app", target.getString("shareMode", null))
        assertEquals(1, deleted)
    }

    @Test
    fun `값이 없는 항목은 건너뛰고 옮긴다`() {
        legacy.edit().putString("refreshToken", "token").commit()
        val withNull =
            object : SharedPreferences by legacy {
                override fun getAll(): Map<String, *> = legacy.all + ("removed" to null)
            }

        migrate(openLegacy = { withNull })

        assertEquals(mapOf("refreshToken" to "token"), target.all)
        assertEquals(1, deleted)
    }

    @Test
    fun `옮긴 값이 다르게 읽히면 새 저장소를 비우고 이번 실행은 옛 저장소를 쓴다`() {
        legacy.edit().putString("refreshToken", "token").commit()
        var reads = 0
        val lossy =
            object : SharedPreferences by target {
                // 첫 읽기는 비어 있는지 보는 것이고, 그다음이 옮긴 뒤의 확인.
                override fun getAll(): Map<String, *> = if (reads++ == 0) target.all else target.all.mapValues { "corrupted" }
            }

        val opened = migrate(openTarget = { lossy })

        assertSame(legacy, opened)
        assertTrue(target.all.isEmpty())
        assertEquals(0, deleted)
    }

    @Test
    fun `새 저장소를 열 수 없으면 이번 실행은 옛 저장소를 쓴다`() {
        legacy.edit().putString("refreshToken", "token").commit()

        val opened = migrate(openTarget = { throw KeyStoreException("keystore unavailable") })

        assertSame(legacy, opened)
        assertEquals(0, deleted)
    }

    @Test
    fun `옛 저장소도 열 수 없으면 실패를 그대로 알린다`() {
        assertThrows(KeyStoreException::class.java) {
            migrate(openLegacy = { throw KeyStoreException("legacy master key is gone") })
        }
        assertEquals(0, deleted)
    }
}
