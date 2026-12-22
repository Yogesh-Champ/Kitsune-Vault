/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.vault

import android.content.Context
import android.util.Base64
import androidx.biometric.BiometricManager
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Manages optional PIN and biometric locking for Private Vault.
 * PINs are stored as salted SHA-256 hashes (never plaintext).
 */
object VaultLockManager {
    private const val PREFS_NAME = "kitsune_vault_lock_prefs"
    private const val KEY_ENABLED = "vault_lock_enabled"
    private const val KEY_PIN_HASH = "vault_pin_hash"
    private const val KEY_PIN_SALT = "vault_pin_salt"
    private const val KEY_BIOMETRIC_ENABLED = "vault_biometric_enabled"

    @Volatile
    var isSessionUnlocked: Boolean = false

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun hasPin(context: Context): Boolean =
        !prefs(context).getString(KEY_PIN_HASH, null).isNullOrBlank()

    fun isLockEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false) && hasPin(context)

    fun isBiometricEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BIOMETRIC_ENABLED, true)

    fun setBiometricEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled).apply()
    }

    fun canUseBiometric(context: Context): Boolean {
        val result = BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK,
        )
        return result == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun setPinAndEnable(context: Context, pin: String) {
        val cleanPin = pin.trim()
        require(cleanPin.length in 4..8 && cleanPin.all { it.isDigit() }) {
            "PIN must be 4 to 8 digits"
        }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = sha256(salt, cleanPin)
        prefs(context).edit()
            .putString(KEY_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_PIN_HASH, hash)
            .putBoolean(KEY_ENABLED, true)
            .apply()
        isSessionUnlocked = true
    }

    fun setLockEnabled(context: Context, enabled: Boolean) {
        if (enabled && !hasPin(context)) return
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (!enabled) {
            isSessionUnlocked = true
        }
    }

    fun verifyPin(context: Context, pin: String): Boolean {
        val p = prefs(context)
        val saltB64 = p.getString(KEY_PIN_SALT, null) ?: return false
        val expectedHash = p.getString(KEY_PIN_HASH, null) ?: return false
        val salt = runCatching { Base64.decode(saltB64, Base64.NO_WRAP) }.getOrNull() ?: return false
        val actualHash = sha256(salt, pin.trim())
        val matches = MessageDigest.isEqual(actualHash.toByteArray(), expectedHash.toByteArray())
        if (matches) {
            isSessionUnlocked = true
        }
        return matches
    }

    fun lockNow() {
        isSessionUnlocked = false
    }

    private fun sha256(salt: ByteArray, value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        val out = digest.digest(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }
}
