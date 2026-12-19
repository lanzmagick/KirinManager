package com.lanzmagick.kirinmanager.patch.api

/**
 * Persistence port for a source's accepted signing-key fingerprint.
 *
 * Fingerprints are public integrity identifiers, not private keys. Implementations
 * must make compare-and-set updates atomic so parallel import/update operations
 * cannot silently replace an existing source pin.
 */
interface BundleSignerPinStore {
    fun getPinnedFingerprint(sourceId: String): String?

    fun compareAndSetPinnedFingerprint(
        sourceId: String,
        expectedFingerprint: String?,
        newFingerprint: String,
    ): Boolean

    fun removePinnedFingerprint(sourceId: String): Boolean
}
