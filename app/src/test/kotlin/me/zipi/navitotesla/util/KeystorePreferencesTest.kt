package me.zipi.navitotesla.util

import android.content.Context
import android.content.SharedPreferences
import me.zipi.navitotesla.TestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.security.GeneralSecurityException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = TestApplication::class)
class KeystorePreferencesTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val file: SharedPreferences = context.getSharedPreferences("keystore-prefs-test", Context.MODE_PRIVATE)

    // Keystore 대신 값을 뒤집어 두는 가짜. 감싼 값이 원본과 달라야 데이터 키가 평문으로 저장되지 않았는지 볼 수 있음.
    private val wrapper =
        object : KeyWrapper {
            override fun wrap(plain: ByteArray) = plain.reversedArray()

            override fun unwrap(wrapped: ByteArray) = wrapped.reversedArray()
        }

    private fun open() = KeystorePreferences(file, wrapper)

    @Test
    fun `타입별 값을 저장하고 다시 열어도 그대로 읽는다`() {
        open()
            .edit()
            .putString("s", "토큰 값")
            .putBoolean("b", true)
            .putLong("l", Long.MAX_VALUE)
            .putInt("i", -7)
            .putFloat("f", 1.5f)
            .putStringSet("set", setOf("a", "나"))
            .commit()

        val reopened = open()

        assertEquals("토큰 값", reopened.getString("s", null))
        assertTrue(reopened.getBoolean("b", false))
        assertEquals(Long.MAX_VALUE, reopened.getLong("l", 0))
        assertEquals(-7, reopened.getInt("i", 0))
        assertEquals(1.5f, reopened.getFloat("f", 0f))
        assertEquals(setOf("a", "나"), reopened.getStringSet("set", null))
        assertEquals(setOf("s", "b", "l", "i", "f", "set"), reopened.all.keys)
    }

    @Test
    fun `없는 값은 기본값을 돌려준다`() {
        val prefs = open()

        assertNull(prefs.getString("none", null))
        assertEquals(3L, prefs.getLong("none", 3L))
        assertFalse(prefs.contains("none"))
    }

    @Test
    fun `파일에는 값이 평문으로 남지 않는다`() {
        open().edit().putString("refreshToken", "secret-token-value").commit()

        assertFalse(file.all.values.any { it.toString().contains("secret-token-value") })
    }

    @Test
    fun `같은 값을 두 번 저장해도 저장된 내용은 매번 다르다`() {
        val prefs = open()
        prefs.edit().putString("k", "same").commit()
        val first = file.getString("k", null)
        prefs.edit().putString("k", "same").commit()

        assertFalse(first == file.getString("k", null))
    }

    @Test
    fun `지우거나 비운 뒤에도 다시 쓰고 읽을 수 있다`() {
        val prefs = open()
        prefs.edit().putString("a", "1").putString("b", "2").commit()

        prefs.edit().remove("a").commit()
        assertNull(prefs.getString("a", null))
        assertEquals("2", prefs.getString("b", null))

        prefs.edit().clear().putString("c", "3").commit()
        assertEquals(mapOf("c" to "3"), open().all)
    }

    @Test
    fun `변조된 값은 읽지 않는다`() {
        val prefs = open()
        prefs.edit().putString("k", "value").commit()
        val stored = file.getString("k", null)!!
        val flipped = if (stored.last() == 'A') 'B' else 'A'
        file.edit().putString("k", stored.dropLast(1) + flipped).commit()

        assertThrows(SecurityException::class.java) { prefs.getString("k", null) }
    }

    @Test
    fun `다른 이름으로 옮긴 값은 읽지 않는다`() {
        val prefs = open()
        prefs.edit().putString("accessToken", "value").commit()
        file.edit().putString("refreshToken", file.getString("accessToken", null)).commit()

        assertThrows(SecurityException::class.java) { prefs.getString("refreshToken", null) }
    }

    @Test
    fun `데이터 키 없이 값만 남아 있으면 열지 않는다`() {
        file.edit().putString("k", "garbage").commit()

        assertThrows(GeneralSecurityException::class.java) { open() }
    }
}
