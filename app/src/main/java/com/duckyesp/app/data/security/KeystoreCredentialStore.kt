package com.duckyesp.app.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.duckyesp.app.domain.protocol.CredentialStore
import com.duckyesp.app.domain.protocol.ProtocolConstants
import com.duckyesp.app.domain.protocol.StoredCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class KeystoreCredentialStore(context: Context) : CredentialStore {
    private val prefs = context.applicationContext.getSharedPreferences("duckyesp_credentials", Context.MODE_PRIVATE)

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }
        if (!keyStore.containsAlias(ALIAS)) {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
            generator.init(
                KeyGenParameterSpec.Builder(
                    ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generator.generateKey()
        }
        return keyStore.getKey(ALIAS, null) as SecretKey
    }

    override suspend fun load(address: String): StoredCredentials? = withContext(Dispatchers.IO) {
        val encoded = prefs.getString(prefKey(address), null) ?: return@withContext null
        try {
            val blob = Base64.decode(encoded, Base64.NO_WRAP)
            val iv = blob.copyOfRange(0, IV_BYTES)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
            val plain = cipher.doFinal(blob, IV_BYTES, blob.size - IV_BYTES)
            if (plain.size != ProtocolConstants.SALT_BYTES + ProtocolConstants.KEY_BYTES) {
                prefs.edit().remove(prefKey(address)).apply()
                return@withContext null
            }
            StoredCredentials(
                salt = plain.copyOfRange(0, ProtocolConstants.SALT_BYTES),
                key = plain.copyOfRange(ProtocolConstants.SALT_BYTES, plain.size)
            )
        } catch (e: java.security.GeneralSecurityException) {
            prefs.edit().remove(prefKey(address)).apply()
            null
        } catch (e: IllegalArgumentException) {
            prefs.edit().remove(prefKey(address)).apply()
            null
        }
    }

    override suspend fun save(address: String, credentials: StoredCredentials) {
        withContext(Dispatchers.IO) {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val encrypted = cipher.doFinal(credentials.salt + credentials.key)
            val blob = cipher.iv + encrypted
            prefs.edit().putString(prefKey(address), Base64.encodeToString(blob, Base64.NO_WRAP)).apply()
        }
    }

    override suspend fun clear(address: String) {
        withContext(Dispatchers.IO) { prefs.edit().remove(prefKey(address)).apply() }
    }

    private fun prefKey(address: String) = "dev_" + address.uppercase()

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "duckyesp_credential_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
