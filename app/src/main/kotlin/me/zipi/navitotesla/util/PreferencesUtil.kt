package me.zipi.navitotesla.util

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.VisibleForTesting
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.zipi.navitotesla.model.SendMode
import me.zipi.navitotesla.model.Token
import java.security.KeyStore
import java.util.Locale
import java.util.concurrent.CountDownLatch

class PreferencesUnavailableException(
    cause: Throwable?,
) : IllegalStateException("PreferencesUtil initialization failed", cause)

object PreferencesUtil {
    private const val PREFERENCES_FILE_NAME = "settings"
    private const val KEY_DEFAULT_SEND_MODE = "defaultSendMode"
    private const val KEY_FALLBACK_SEND_MODE = "fallbackSendMode"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"

    @Volatile
    private var instance: SharedPreferences? = null

    @Volatile
    private var initError: Throwable? = null

    @Volatile
    private var initLatch = CountDownLatch(1)

    internal var openStore: (Context) -> SharedPreferences = ::openEncryptedStore
    internal var wipeStore: (Context) -> Unit = ::wipeEncryptedStore

    suspend fun initialize(applicationContext: Context) {
        if (instance != null) return
        try {
            withContext(Dispatchers.IO) {
                instance = openStore(applicationContext)
            }
        } catch (e: Exception) {
            initError = e
            AnalysisUtil.recordException(e, "prefs: init")
        } finally {
            initLatch.countDown()
        }
    }

    suspend fun isAvailable(): Boolean =
        withContext(Dispatchers.IO) {
            initLatch.await()
            instance != null
        }

    /** 열 수 없게 된 저장소와 암호화 키를 지우고 새로 만듦. 저장된 값은 모두 사라짐. */
    suspend fun reset(applicationContext: Context): Boolean =
        withContext(Dispatchers.IO) {
            try {
                wipeStore(applicationContext)
                instance = openStore(applicationContext)
                initError = null
                true
            } catch (e: Exception) {
                AnalysisUtil.recordException(e, "prefs: reset")
                false
            }
        }

    private fun openEncryptedStore(context: Context): SharedPreferences {
        val masterKey =
            MasterKey
                .Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
        return EncryptedSharedPreferences.create(
            context,
            PREFERENCES_FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private fun wipeEncryptedStore(context: Context) {
        context.deleteSharedPreferences(PREFERENCES_FILE_NAME)
        // 파일만 지워도 열리는 경우가 있으므로 키 삭제 실패로 초기화를 중단하지 않음.
        try {
            KeyStore
                .getInstance(ANDROID_KEYSTORE)
                .apply { load(null) }
                .deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
        } catch (e: Exception) {
            AnalysisUtil.warn("prefs: master key delete failed", e)
        }
    }

    private fun prefs(): SharedPreferences {
        instance?.let { return it }
        initLatch.await()
        return instance ?: throw PreferencesUnavailableException(initError)
    }

    // Crashlytics 는 세션당 비치명 예외를 최근 8건만 보관함. 호출마다 보고하면 initialize 가 남긴 원인 예외가 밀려남.
    private fun reportFailure(
        e: Exception,
        context: String,
    ) {
        if (e is PreferencesUnavailableException) {
            AnalysisUtil.warn("$context: store unavailable")
        } else {
            AnalysisUtil.recordException(e, context)
        }
    }

    @VisibleForTesting
    internal fun resetStateForTest() {
        instance = null
        initError = null
        initLatch = CountDownLatch(1)
        openStore = ::openEncryptedStore
        wipeStore = ::wipeEncryptedStore
    }

    suspend fun remove(key: String): Boolean =
        withContext(Dispatchers.IO) {
            try {
                prefs().edit { remove(key) }
                true
            } catch (e: Exception) {
                reportFailure(e, "prefs: remove key=$key")
                false
            }
        }

    suspend fun clear() {
        withContext(Dispatchers.IO) {
            try {
                prefs().edit { clear() }
            } catch (e: Exception) {
                reportFailure(e, "prefs: clear")
            }
        }
    }

    suspend fun put(
        key: String,
        value: Boolean,
    ): Boolean =
        withContext(Dispatchers.IO) {
            try {
                prefs().edit { putBoolean(key, value) }
                true
            } catch (e: Exception) {
                reportFailure(e, "prefs: put boolean key=$key")
                false
            }
        }

    suspend fun put(
        key: String,
        value: Long,
    ): Boolean =
        withContext(Dispatchers.IO) {
            try {
                prefs().edit { putLong(key, value) }
                true
            } catch (e: Exception) {
                reportFailure(e, "prefs: put long key=$key")
                false
            }
        }

    suspend fun put(
        key: String,
        value: String,
    ): Boolean =
        withContext(Dispatchers.IO) {
            try {
                prefs().edit { putString(key, value) }
                true
            } catch (e: Exception) {
                reportFailure(e, "prefs: put string key=$key")
                false
            }
        }

    suspend fun getString(
        key: String,
        defaultValue: String?,
    ): String? =
        withContext(Dispatchers.IO) {
            try {
                prefs().getString(key, defaultValue)
            } catch (e: Exception) {
                reportFailure(e, "prefs: get string key=$key")
                defaultValue
            }
        }

    fun getStringSync(
        key: String,
        defaultValue: String?,
    ): String? =
        try {
            prefs().getString(key, defaultValue)
        } catch (e: Exception) {
            reportFailure(e, "prefs: get string sync key=$key")
            defaultValue
        }

    fun getBooleanSync(
        key: String,
        defaultValue: Boolean,
    ): Boolean =
        try {
            prefs().getBoolean(key, defaultValue)
        } catch (e: Exception) {
            reportFailure(e, "prefs: get boolean sync key=$key")
            defaultValue
        }

    suspend fun getString(key: String): String? = getString(key, null)

    suspend fun getBoolean(
        key: String,
        defaultValue: Boolean,
    ): Boolean =
        withContext(Dispatchers.IO) {
            try {
                prefs().getBoolean(key, defaultValue)
            } catch (e: Exception) {
                reportFailure(e, "prefs: get boolean key=$key")
                defaultValue
            }
        }

    suspend fun getLong(key: String): Long? =
        withContext(Dispatchers.IO) {
            try {
                val result = prefs().getLong(key, -1)
                if (result == -1L) null else result
            } catch (e: Exception) {
                reportFailure(e, "prefs: get long key=$key")
                null
            }
        }

    fun getLongSync(key: String): Long? =
        try {
            val result = prefs().getLong(key, -1)
            if (result == -1L) null else result
        } catch (e: Exception) {
            reportFailure(e, "prefs: get long sync key=$key")
            null
        }

    suspend fun getLong(
        key: String,
        defaultValue: Long,
    ): Long =
        withContext(Dispatchers.IO) {
            try {
                prefs().getLong(key, defaultValue)
            } catch (e: Exception) {
                reportFailure(e, "prefs: get long key=$key")
                defaultValue
            }
        }

    suspend fun saveToken(token: Token) {
        put("refreshToken", token.refreshToken)
        put("accessToken", token.accessToken)
        put("tokenUpdated", System.currentTimeMillis())
    }

    suspend fun expireToken() {
        if (getString("refreshToken") != null) {
            put("tokenUpdated", 0L)
        }
    }

    suspend fun loadToken(): Token? =
        if (getString("refreshToken") != null) {
            Token(
                refreshToken = getString("refreshToken")!!,
                accessToken = getString("accessToken")!!,
                updated = getLong("tokenUpdated")!!,
            )
        } else {
            null
        }

    fun loadTokenSync(): Token? =
        if (getStringSync("refreshToken", null) != null) {
            Token(
                refreshToken = getStringSync("refreshToken", null)!!,
                accessToken = getStringSync("accessToken", null)!!,
                updated = getLongSync("tokenUpdated")!!,
            )
        } else {
            null
        }

    suspend fun getDefaultSendMode(): SendMode = getSendMode(KEY_DEFAULT_SEND_MODE)

    suspend fun getFallbackSendMode(): SendMode = getSendMode(KEY_FALLBACK_SEND_MODE)

    suspend fun setDefaultSendMode(mode: SendMode) {
        put(KEY_DEFAULT_SEND_MODE, mode.name.lowercase(Locale.ROOT))
    }

    suspend fun setFallbackSendMode(mode: SendMode) {
        put(KEY_FALLBACK_SEND_MODE, mode.name.lowercase(Locale.ROOT))
    }

    private suspend fun getSendMode(key: String): SendMode {
        val raw = getString(key, SendMode.ROAD.name.lowercase(Locale.ROOT)) ?: return SendMode.ROAD
        return runCatching { SendMode.valueOf(raw.uppercase(Locale.ROOT)) }
            .getOrElse { SendMode.ROAD }
    }
}
