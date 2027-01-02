package me.zipi.navitotesla.util

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File

/**
 * security-crypto 로 저장한 옛 설정 파일을 새 저장소로 옮김.
 * 2027-07 이후 security-crypto 의존성과 함께 제거 (https://github.com/zipizigi/NaviToTesla/issues/524).
 */
internal object LegacyEncryptedPreferences {
    private const val FILE_NAME = "settings"

    // 쓰다가 중단되면 .bak 만 남고, 다음에 열 때 그것으로 복원됨.
    fun exists(context: Context): Boolean {
        val dir = File(context.applicationInfo.dataDir, "shared_prefs")
        return File(dir, "$FILE_NAME.xml").exists() || File(dir, "$FILE_NAME.xml.bak").exists()
    }

    fun open(
        context: Context,
        fileName: String = FILE_NAME,
        masterKeyAlias: String = MasterKey.DEFAULT_MASTER_KEY_ALIAS,
    ): SharedPreferences {
        val masterKey =
            MasterKey
                .Builder(context, masterKeyAlias)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
        return EncryptedSharedPreferences.create(
            context,
            fileName,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    // 파일이 남았는데 키만 지우면 다음 실행에서 옛 파일을 열지 못해 앱이 막힘.
    fun delete(context: Context) {
        if (!context.deleteSharedPreferences(FILE_NAME)) {
            AnalysisUtil.warn("prefs: legacy file delete failed")
            return
        }
        try {
            KeystoreKeyWrapper.deleteKey(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
        } catch (e: Exception) {
            AnalysisUtil.warn("prefs: legacy master key delete failed", e)
        }
    }

    fun openMigrated(
        context: Context,
        openTarget: () -> SharedPreferences,
    ): SharedPreferences = openMigrated(openTarget, { open(context) }) { delete(context) }

    /**
     * 옮기지 못하면 이번 실행은 옛 저장소를 그대로 쓰고 다음 실행에서 다시 시도함.
     * 새 저장소에 이미 값이 있으면 지난번에 옮긴 뒤 옛 파일만 못 지운 것이므로 옛 파일을 열지 않고 지움.
     */
    fun openMigrated(
        openTarget: () -> SharedPreferences,
        openLegacy: () -> SharedPreferences,
        deleteLegacy: () -> Unit,
    ): SharedPreferences {
        val target =
            try {
                openTarget()
            } catch (e: Exception) {
                AnalysisUtil.recordException(e, "prefs: new store unavailable, keep legacy")
                return openLegacy()
            }
        if (target.all.isEmpty()) {
            val legacy = openLegacy()
            try {
                copy(legacy, target)
            } catch (e: Exception) {
                AnalysisUtil.recordException(e, "prefs: migration failed, keep legacy")
                runCatching { target.edit().clear().commit() }
                return legacy
            }
        }
        deleteLegacy()
        return target
    }

    private fun copy(
        legacy: SharedPreferences,
        target: SharedPreferences,
    ) {
        val values = legacy.all.filterValues { it != null }
        val editor = target.edit()
        values.forEach { (key, value) ->
            @Suppress("UNCHECKED_CAST")
            when (value) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Long -> editor.putLong(key, value)
                is Int -> editor.putInt(key, value)
                is Float -> editor.putFloat(key, value)
                is Set<*> -> editor.putStringSet(key, value as Set<String>)
            }
        }
        check(editor.commit() && target.all == values) { "legacy preferences were not copied intact" }
    }
}
