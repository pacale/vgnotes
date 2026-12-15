package com.notebelle.core.data.ai

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import com.notebelle.core.model.l10nText
import java.nio.charset.StandardCharsets
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Cifra e decifra localmente l'API key di AI Studio tramite Android Keystore (AES-256-GCM).
 * Le chiavi cifrate sono marcate non-portabili in AppPreferences e non vengono mai esportate nei backup.
 * Rigenera automaticamente l'alias se il Keystore di sistema lo invalida dopo un aggiornamento OS.
 */
object AiCredentialStore {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "VGnotesAiStudioApiKeyV1"
    private const val PREFIX_GCM = "gcm1:"
    private const val GCM_TAG_BITS = 128

    fun encryptResult(plain: String): Result<String> {
        if (plain.isEmpty()) return Result.success("")
        return runCatching { encryptInternal(plain, allowRecreateOnFailure = true) }
    }

    fun decryptResult(stored: String): Result<String> {
        if (stored.isEmpty()) return Result.success("")
        if (!stored.startsWith(PREFIX_GCM)) {
            return Result.failure(
                IllegalArgumentException(
                    l10nText("Formato chiave cifrata non valido", "Invalid encrypted key format"),
                ),
            )
        }
        return runCatching {
            val raw = Base64.decode(stored.removePrefix(PREFIX_GCM), Base64.NO_WRAP)
            if (raw.size < 14) error(l10nText("Dati cifrati troncati", "Truncated encrypted data"))
            val ivLen = raw[0].toInt() and 0xFF
            if (ivLen <= 0 || 1 + ivLen >= raw.size) error(l10nText("IV non valido", "Invalid IV"))
            val iv = raw.copyOfRange(1, 1 + ivLen)
            val cipherBytes = raw.copyOfRange(1 + ivLen, raw.size)
            val key = getOrCreateKey(forceRecreate = false)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
        }
    }

    fun encrypt(plain: String): String = encryptResult(plain).getOrElse { "" }

    fun decrypt(stored: String): String = decryptResult(stored).getOrElse { "" }

    private fun encryptInternal(plain: String, allowRecreateOnFailure: Boolean): String {
        return try {
            val key = getOrCreateKey(forceRecreate = false)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
            val combined = ByteArray(1 + iv.size + encrypted.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
            PREFIX_GCM + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (err: Throwable) {
            val isInvalidated = err is KeyPermanentlyInvalidatedException ||
                err is UnrecoverableKeyException ||
                err is InvalidKeyException
            if (allowRecreateOnFailure && isInvalidated) {
                getOrCreateKey(forceRecreate = true)
                encryptInternal(plain, allowRecreateOnFailure = false)
            } else {
                throw err
            }
        }
    }

    private fun getOrCreateKey(forceRecreate: Boolean): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (forceRecreate) {
            runCatching { if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS) }
        } else {
            val existing = runCatching { ks.getKey(KEY_ALIAS, null) as? SecretKey }.getOrNull()
            if (existing != null) return existing
            runCatching { if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS) }
        }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }
}
