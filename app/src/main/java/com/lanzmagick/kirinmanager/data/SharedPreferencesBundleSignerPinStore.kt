package com.lanzmagick.kirinmanager.data

import android.content.Context
import android.content.SharedPreferences
import com.lanzmagick.kirinmanager.patch.api.BundleSignerPinStore
import java.util.Base64
import java.util.Locale

/**
 * Persists source signer fingerprints in the app-private patch-source preferences.
 *
 * Fingerprints are public integrity pins, not private signing keys. Updates use
 * synchronous commits and a process-wide lock so competing operations cannot
 * silently overwrite an existing pin.
 */
class SharedPreferencesBundleSignerPinStore(context: Context) : BundleSignerPinStore {
    private val preferences: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE,
    )

    override fun getPinnedFingerprint(sourceId: String): String? {
        val key = storageKeyForSource(sourceId) ?: return null
        return synchronized(lock) {
            preferences.getString(key, null)?.let(::normalizeFingerprint)
        }
    }

    override fun compareAndSetPinnedFingerprint(
        sourceId: String,
        expectedFingerprint: String?,
        newFingerprint: String,
    ): Boolean {
        val key = storageKeyForSource(sourceId) ?: return false
        val expected = expectedFingerprint?.let(::normalizeFingerprint)
        val replacement = normalizeFingerprint(newFingerprint) ?: return false
        if (expectedFingerprint != null && expected == null) return false

        return synchronized(lock) {
            val hasCurrentPin = preferences.contains(key)
            val currentRaw = preferences.getString(key, null)
            val current = currentRaw?.let(::normalizeFingerprint)

            val matchesExpected = when {
                expected == null -> !hasCurrentPin
                else -> hasCurrentPin && current == expected
            }
            if (!matchesExpected) return@synchronized false

            preferences.edit().putString(key, replacement).commit()
        }
    }

    override fun removePinnedFingerprint(sourceId: String): Boolean {
        val key = storageKeyForSource(sourceId) ?: return false
        return synchronized(lock) {
            if (!preferences.contains(key)) return@synchronized false
            preferences.edit().remove(key).commit()
        }
    }

    private fun normalizeFingerprint(value: String): String? {
        val normalized = value.replace(":", "").trim().uppercase(Locale.ROOT)
        return normalized.takeIf(FINGERPRINT_PATTERN::matches)
    }

    companion object {
        const val PREFERENCES_NAME = "kirin_patch_sources"
        private const val PIN_PREFIX = "bundle_signer_pin_"
        private const val MAX_SOURCE_ID_LENGTH = 128

        private val lock = Any()
        private val FINGERPRINT_PATTERN = Regex("[A-F0-9]{64}")

        /** Stable private-preference key used to remove a pin with its source. */
        fun storageKeyForSource(sourceId: String): String? {
            if (sourceId.isBlank() || sourceId.length > MAX_SOURCE_ID_LENGTH) return null
            val encodedId = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(sourceId.toByteArray(Charsets.UTF_8))
            return PIN_PREFIX + encodedId
        }
    }
}
