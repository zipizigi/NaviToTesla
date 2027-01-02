package me.zipi.navitotesla.util

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** 데이터 키를 감싸고 푸는 쪽. 운영에서는 Android Keystore 가 맡음. */
internal interface KeyWrapper {
    fun wrap(plain: ByteArray): ByteArray

    fun unwrap(wrapped: ByteArray): ByteArray
}

internal class KeystoreKeyWrapper(
    private val alias: String,
) : KeyWrapper {
    private fun existingKey(): SecretKey? = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.getKey(alias, null) as? SecretKey

    private fun generateKey(): SecretKey {
        val spec =
            KeyGenParameterSpec
                .Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }

    // Keystore 키는 IV 를 직접 정할 수 없어 Keystore 가 만든 IV 를 앞에 붙여 둠.
    override fun wrap(plain: ByteArray): ByteArray =
        retrying {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, existingKey() ?: generateKey())
            cipher.iv + cipher.doFinal(plain)
        }

    // Android 11 이하는 Keystore 조회가 잠깐 실패해도 null 을 돌려줌. 여기서 키를 새로 만들면 기존 키가 지워져 저장된 값을 영영 못 읽음.
    override fun unwrap(wrapped: ByteArray): ByteArray =
        retrying {
            val key = existingKey() ?: throw GeneralSecurityException("keystore key is missing")
            gcmOpen(key, wrapped, null)
        }

    // Keystore 는 일시적으로 실패하는 일이 있어 한 번 더 시도함. 내용이 맞지 않는 것은 다시 해도 같으므로 제외.
    private fun <T> retrying(block: () -> T): T =
        try {
            block()
        } catch (e: AEADBadTagException) {
            throw e
        } catch (e: Exception) {
            if (e !is GeneralSecurityException && e !is ProviderException) throw e
            Thread.sleep(RETRY_DELAY_MS)
            block()
        }

    companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val RETRY_DELAY_MS = 50L

        fun deleteKey(alias: String) {
            KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.deleteEntry(alias)
        }
    }
}

private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val KEY_BITS = 256
private const val TAG_BITS = 128
private const val IV_BYTES = 12

/** [sealed] 는 IV 뒤에 암호문과 태그가 붙은 형식. */
private fun gcmOpen(
    key: SecretKey,
    sealed: ByteArray,
    aad: ByteArray?,
): ByteArray {
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
    aad?.let { cipher.updateAAD(it) }
    return cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
}

/**
 * 값을 AES-256-GCM 으로 암호화해 [store] 에 두는 SharedPreferences.
 * 값마다 Keystore 를 부르면 느리므로, Keystore 는 열 때 데이터 키를 푸는 데만 씀.
 * 키 이름은 평문으로 두고, 값을 다른 이름으로 옮기면 읽히지 않게 이름을 인증 데이터로 묶음.
 */
internal class KeystorePreferences(
    private val store: SharedPreferences,
    wrapper: KeyWrapper,
) : SharedPreferences {
    private val random = SecureRandom()
    private val dataKey: SecretKey = loadOrCreateDataKey(wrapper)

    private fun loadOrCreateDataKey(wrapper: KeyWrapper): SecretKey {
        val wrapped = store.getString(DATA_KEY_ENTRY, null)
        if (wrapped != null) {
            return SecretKeySpec(wrapper.unwrap(Base64.decode(wrapped, Base64.NO_WRAP)), KeyProperties.KEY_ALGORITHM_AES)
        }
        if (store.all.isNotEmpty()) throw GeneralSecurityException("data key is missing")
        val raw = ByteArray(KEY_BITS / 8).also { random.nextBytes(it) }
        val saved =
            store
                .edit()
                .putString(DATA_KEY_ENTRY, Base64.encodeToString(wrapper.wrap(raw), Base64.NO_WRAP))
                .commit()
        if (!saved) throw GeneralSecurityException("data key could not be saved")
        return SecretKeySpec(raw, KeyProperties.KEY_ALGORITHM_AES)
    }

    private fun encrypt(
        name: String,
        value: Any,
    ): String {
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, dataKey, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(name.toByteArray())
        return Base64.encodeToString(iv + cipher.doFinal(encode(value)), Base64.NO_WRAP)
    }

    private fun decrypt(name: String): Any? {
        val stored = store.getString(name, null) ?: return null
        try {
            return decode(gcmOpen(dataKey, Base64.decode(stored, Base64.NO_WRAP), name.toByteArray()))
        } catch (e: Exception) {
            throw SecurityException("could not decrypt value", e)
        }
    }

    private fun encode(value: Any): ByteArray =
        when (value) {
            is String -> {
                byteArrayOf(TYPE_STRING) + value.toByteArray()
            }

            is Boolean -> {
                byteArrayOf(TYPE_BOOLEAN, if (value) 1 else 0)
            }

            is Long -> {
                ByteBuffer.allocate(1 + Long.SIZE_BYTES).put(TYPE_LONG).putLong(value).array()
            }

            is Int -> {
                ByteBuffer.allocate(1 + Int.SIZE_BYTES).put(TYPE_INT).putInt(value).array()
            }

            is Float -> {
                ByteBuffer.allocate(1 + Float.SIZE_BYTES).put(TYPE_FLOAT).putFloat(value).array()
            }

            is Set<*> -> {
                val items = value.map { (it as String).toByteArray() }
                val buffer = ByteBuffer.allocate(1 + items.sumOf { Int.SIZE_BYTES + it.size }).put(TYPE_STRING_SET)
                items.forEach { buffer.putInt(it.size).put(it) }
                buffer.array()
            }

            else -> {
                throw IllegalArgumentException("unsupported type ${value.javaClass.name}")
            }
        }

    private fun decode(plain: ByteArray): Any {
        val buffer = ByteBuffer.wrap(plain)
        return when (val type = buffer.get()) {
            TYPE_STRING -> {
                String(plain, 1, plain.size - 1)
            }

            TYPE_BOOLEAN -> {
                buffer.get() != 0.toByte()
            }

            TYPE_LONG -> {
                buffer.getLong()
            }

            TYPE_INT -> {
                buffer.getInt()
            }

            TYPE_FLOAT -> {
                buffer.getFloat()
            }

            TYPE_STRING_SET -> {
                val items = mutableSetOf<String>()
                while (buffer.hasRemaining()) {
                    val item = ByteArray(buffer.getInt())
                    buffer.get(item)
                    items += String(item)
                }
                items
            }

            else -> {
                throw GeneralSecurityException("unknown value type $type")
            }
        }
    }

    private fun valueKeys(): List<String> = store.all.keys.filter { it != DATA_KEY_ENTRY }

    override fun getAll(): Map<String, *> = valueKeys().associateWith { decrypt(it) }

    override fun getString(
        key: String,
        defValue: String?,
    ): String? = decrypt(key) as String? ?: defValue

    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(
        key: String,
        defValues: Set<String>?,
    ): Set<String>? = decrypt(key) as Set<String>? ?: defValues

    override fun getInt(
        key: String,
        defValue: Int,
    ): Int = decrypt(key) as Int? ?: defValue

    override fun getLong(
        key: String,
        defValue: Long,
    ): Long = decrypt(key) as Long? ?: defValue

    override fun getFloat(
        key: String,
        defValue: Float,
    ): Float = decrypt(key) as Float? ?: defValue

    override fun getBoolean(
        key: String,
        defValue: Boolean,
    ): Boolean = decrypt(key) as Boolean? ?: defValue

    override fun contains(key: String): Boolean = key != DATA_KEY_ENTRY && store.contains(key)

    override fun edit(): SharedPreferences.Editor = Editor()

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?): Unit =
        throw UnsupportedOperationException()

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?): Unit =
        throw UnsupportedOperationException()

    private inner class Editor : SharedPreferences.Editor {
        private val changes = LinkedHashMap<String, Any?>()
        private var clear = false

        private fun put(
            key: String,
            value: Any?,
        ): SharedPreferences.Editor {
            require(key != DATA_KEY_ENTRY) { "reserved key" }
            changes[key] = value
            return this
        }

        override fun putString(
            key: String,
            value: String?,
        ) = put(key, value)

        override fun putStringSet(
            key: String,
            values: Set<String>?,
        ) = put(key, values)

        override fun putInt(
            key: String,
            value: Int,
        ) = put(key, value)

        override fun putLong(
            key: String,
            value: Long,
        ) = put(key, value)

        override fun putFloat(
            key: String,
            value: Float,
        ) = put(key, value)

        override fun putBoolean(
            key: String,
            value: Boolean,
        ) = put(key, value)

        override fun remove(key: String) = put(key, null)

        override fun clear(): SharedPreferences.Editor {
            clear = true
            return this
        }

        // clear 가 데이터 키까지 지우면 이후에 쓴 값을 읽을 수 없으므로 값 항목만 지움.
        private fun build(): SharedPreferences.Editor {
            val editor = store.edit()
            if (clear) valueKeys().forEach { editor.remove(it) }
            changes.forEach { (key, value) ->
                if (value == null) editor.remove(key) else editor.putString(key, encrypt(key, value))
            }
            return editor
        }

        override fun commit(): Boolean = build().commit()

        override fun apply() = build().apply()
    }

    private companion object {
        const val DATA_KEY_ENTRY = "__data_key__"
        const val TYPE_STRING: Byte = 1
        const val TYPE_BOOLEAN: Byte = 2
        const val TYPE_LONG: Byte = 3
        const val TYPE_INT: Byte = 4
        const val TYPE_FLOAT: Byte = 5
        const val TYPE_STRING_SET: Byte = 6
    }
}
