// Derived from humammalhas/maskan (GPL-3.0), commit db0e887:
//   app/src/main/java/app/maskan/chat/util/ImageStore.kt (AndroidKeyStore key creation, AES/GCM)
//   app/src/main/java/app/maskan/chat/data/repository/KeyRepository.kt (per-provider key API)
//   app/src/main/java/app/maskan/chat/data/repository/EncryptedPrefsFactory.kt (recovery shape)
// GPL-3.0 applies to this file. See PROVENANCE.md.
//
// One change of substance: Maskan stores keys through androidx.security:security-crypto
// (EncryptedSharedPreferences). Google's own reference page now marks that API deprecated
// ("Use android.content.SharedPreferences instead"), checked 2026-12-07, so this file uses the
// direct AndroidKeyStore path Maskan already uses for images, and keeps the preference layout
// and the recovery behaviour of the original.
//
// What it does: one AES-256-GCM key in the Android Keystore, generated on first use and never
// leaving it; each provider's key encrypted separately and stored as base64(iv || ciphertext);
// tampering or a wiped Keystore surfaces as null plus a logged refusal, never as a crash.

package com.thomas0maged.relay.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class KeyVault(
    context: Context,
    private val prefsName: String = "relay.secure"
) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun save(providerId: String, apiKey: String) {
        val sealed = seal(apiKey)
        prefs.edit().putString(entryName(providerId), sealed).apply()
    }

    /** Null when there is no key, or when the stored one cannot be opened any more. */
    fun get(providerId: String): String? {
        val stored = prefs.getString(entryName(providerId), null) ?: return null
        return open(stored)
    }

    fun delete(providerId: String) {
        prefs.edit().remove(entryName(providerId)).apply()
    }

    fun providers(): List<String> = prefs.all.keys
        .filter { it.startsWith(PREFIX) }
        .map { it.removePrefix(PREFIX) }

    /** Called once at startup: plaintext keys from an older build are encrypted and removed. */
    fun migratePlaintext(legacy: SharedPreferences) {
        val editor = prefs.edit()
        var moved = 0
        for ((name, value) in legacy.all) {
            if (value !is String || !value.startsWith(LEGACY_PREFIX)) continue
            val providerId = value.removePrefix(LEGACY_PREFIX)
            val plain = legacy.getString(name, null) ?: continue
            if (prefs.getString(entryName(providerId), null) == null) {
                editor.putString(entryName(providerId), seal(plain))
                moved++
            }
            legacy.edit().remove(name).apply()
        }
        editor.apply()
        if (moved > 0) Log.i(TAG, "migrated $moved plaintext keys into the Keystore")
    }

    // -- the envelope ------------------------------------------------

    private fun seal(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())   // Keystore picks a fresh random IV
        val iv = cipher.iv
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(byteArrayOf(VERSION) + iv + body, Base64.NO_WRAP)
    }

    private fun open(stored: String): String? {
        val raw = try {
            Base64.decode(stored, Base64.NO_WRAP)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "stored key is not base64", e); return null
        }
        if (raw.size < 1 + IV_BYTES + TAG_BYTES || raw[0] != VERSION) {
            Log.w(TAG, "stored key has an unknown envelope")
            return null
        }
        val iv = raw.copyOfRange(1, 1 + IV_BYTES)
        val body = raw.copyOfRange(1 + IV_BYTES, raw.size)
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(body), Charsets.UTF_8)
        } catch (e: Exception) {
            // Wrong Keystore entry, tampered bytes, or a restored backup on another device.
            Log.w(TAG, "stored key refused by the Keystore", e)
            null
        }
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        private const val TAG = "KeyVault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "relay_keyvault_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFIX = "key_"
        private const val LEGACY_PREFIX = "plaintext:"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
        private const val TAG_BYTES = TAG_BITS / 8
        private const val VERSION: Byte = 1

        private fun entryName(providerId: String) = PREFIX + providerId
    }
}
