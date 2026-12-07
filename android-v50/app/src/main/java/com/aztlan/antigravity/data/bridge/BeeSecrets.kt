package com.aztlan.antigravity.data.bridge

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * EthelRedAi 0.1.34 — the key drawer (ported from Bee).
 *
 * The Gemini API key is entered by the pilot on THIS phone, stored
 * encrypted (AES256, Android Keystore master key), and sent nowhere
 * except Google's API endpoint. Never hardcoded, never logged, never
 * shown back. Each phone keeps its own drawer — the key can be
 * plugged into either phone, or both.
 */
object BeeSecrets {

    private const val FILE = "bee_secrets"
    private const val KEY = "gemini_api_key"

    private fun prefs(context: Context) =
        EncryptedSharedPreferences.create(
            context,
            FILE,
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )

    fun saveKey(context: Context, key: String) {
        prefs(context).edit().putString(KEY, key.trim()).apply()
    }

    fun loadKey(context: Context): String =
        try { prefs(context).getString(KEY, "") ?: "" } catch (_: Exception) { "" }

    fun hasKey(context: Context): Boolean = loadKey(context).isNotBlank()
}
