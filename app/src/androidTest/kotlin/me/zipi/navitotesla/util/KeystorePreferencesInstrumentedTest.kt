package me.zipi.navitotesla.util

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** 앱의 실제 설정 파일과 키를 건드리지 않게 이름을 따로 씀. */
@RunWith(AndroidJUnit4::class)
class KeystorePreferencesInstrumentedTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val fileName = "keystore-prefs-it"
    private val legacyFileName = "legacy-prefs-it"
    private val alias = "keystore_prefs_it"
    private val legacyAlias = "legacy_prefs_it"

    private fun open() = KeystorePreferences(context.getSharedPreferences(fileName, Context.MODE_PRIVATE), KeystoreKeyWrapper(alias))

    private fun prefsFile(name: String) = File(context.applicationInfo.dataDir, "shared_prefs/$name.xml")

    @Before
    @After
    fun clean() {
        context.deleteSharedPreferences(fileName)
        context.deleteSharedPreferences(legacyFileName)
        KeystoreKeyWrapper.deleteKey(alias)
        KeystoreKeyWrapper.deleteKey(legacyAlias)
    }

    @Test
    fun keystoreKey_roundTripsValuesAcrossInstances() {
        open()
            .edit()
            .putString("refreshToken", "token-값")
            .putBoolean("appEnabled", false)
            .putLong("tokenUpdated", 1234567890123L)
            .commit()

        val reopened = open()

        assertEquals("token-값", reopened.getString("refreshToken", null))
        assertFalse(reopened.getBoolean("appEnabled", true))
        assertEquals(1234567890123L, reopened.getLong("tokenUpdated", 0))
        assertFalse(prefsFile(fileName).readText().contains("token-값"))
    }

    @Test
    fun securityCryptoFile_isMigratedAndDeleted() {
        val legacy = LegacyEncryptedPreferences.open(context, legacyFileName, legacyAlias)
        legacy
            .edit()
            .putString("refreshToken", "legacy-refresh")
            .putString("accessToken", "legacy-access")
            .putLong("tokenUpdated", 99L)
            .putBoolean("appEnabled", false)
            .putString("shareMode", "app")
            .commit()
        assertTrue(prefsFile(legacyFileName).exists())

        val migrated =
            LegacyEncryptedPreferences.openMigrated(::open, { legacy }) { context.deleteSharedPreferences(legacyFileName) }

        assertEquals("legacy-refresh", migrated.getString("refreshToken", null))
        assertEquals("legacy-access", migrated.getString("accessToken", null))
        assertEquals(99L, migrated.getLong("tokenUpdated", 0))
        assertFalse(migrated.getBoolean("appEnabled", true))
        assertEquals("app", migrated.getString("shareMode", null))
        assertEquals(5, migrated.all.size)
        assertFalse(prefsFile(legacyFileName).exists())
    }

    @Test
    fun lostKeystoreKey_failsToOpenInsteadOfReturningGarbage() {
        open().edit().putString("refreshToken", "token").commit()
        KeystoreKeyWrapper.deleteKey(alias)

        assertThrows(Exception::class.java) { open() }
    }
}
