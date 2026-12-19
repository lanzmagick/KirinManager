package com.lanzmagick.kirinmanager.patch.engine

import com.lanzmagick.kirinmanager.patch.api.BundleSignerPinStore
import com.lanzmagick.kirinmanager.patch.api.PatchBundleInspectionResult
import com.lanzmagick.kirinmanager.patch.api.PatchBundleTrustState
import java.util.Locale

enum class BundleSignerTrustAction {
    TRUST_FIRST_USE,
    KEY_ROTATION,
    PIN_CONFLICT,
    INVALID_FINGERPRINT,
    PERSISTENCE_FAILURE,
    USER_CONFIRMATION_REQUIRED,
    SOURCE_NOT_FOUND,
}

data class BundleSignerTrustResult(
    val action: BundleSignerTrustAction,
    val pinnedFingerprint: String?,
) {
    val wasUpdated: Boolean
        get() = action == BundleSignerTrustAction.TRUST_FIRST_USE ||
            action == BundleSignerTrustAction.KEY_ROTATION
}

/**
 * Explicit source-key trust policy. Inspection alone never creates a trust pin.
 * First-use and rotation operations must be invoked only after user confirmation.
 */
class BundleSignerTrustManager(
    private val pinStore: BundleSignerPinStore,
) {
    fun pinnedFingerprint(sourceId: String): String? {
        if (!isValidSourceId(sourceId)) return null
        return runCatching { pinStore.getPinnedFingerprint(sourceId) }
            .getOrNull()
            ?.let(::normalizeFingerprint)
    }

    fun inspectTrustState(
        sourceId: String,
        inspection: PatchBundleInspectionResult,
    ): PatchBundleTrustState {
        if (!isValidSourceId(sourceId) ||
            inspection.state == PatchBundleTrustState.REJECTED ||
            inspection.bundle == null ||
            inspection.errors.isNotEmpty()
        ) {
            return PatchBundleTrustState.REJECTED
        }

        val signer = normalizeFingerprint(inspection.signerFingerprint)
            ?: return PatchBundleTrustState.REJECTED
        val pinned = pinnedFingerprint(sourceId) ?: return PatchBundleTrustState.TRUST_REQUIRED

        return if (signer == pinned) PatchBundleTrustState.TRUSTED
        else PatchBundleTrustState.REJECTED
    }

    /** Pins the first observed signer only if this source has no existing pin. */
    fun trustFirstUse(sourceId: String, fingerprint: String?): BundleSignerTrustResult {
        val normalized = normalizeFingerprint(fingerprint)
            ?: return BundleSignerTrustResult(BundleSignerTrustAction.INVALID_FINGERPRINT, pinnedFingerprint(sourceId))
        if (!isValidSourceId(sourceId)) {
            return BundleSignerTrustResult(BundleSignerTrustAction.INVALID_FINGERPRINT, null)
        }

        val existing = pinnedFingerprint(sourceId)
        if (existing != null) {
            return BundleSignerTrustResult(BundleSignerTrustAction.PIN_CONFLICT, existing)
        }

        val updated = runCatching {
            pinStore.compareAndSetPinnedFingerprint(
                sourceId = sourceId,
                expectedFingerprint = null,
                newFingerprint = normalized,
            )
        }.getOrDefault(false)

        val current = pinnedFingerprint(sourceId)
        return when {
            updated && current == normalized ->
                BundleSignerTrustResult(BundleSignerTrustAction.TRUST_FIRST_USE, current)
            current != null ->
                BundleSignerTrustResult(BundleSignerTrustAction.PIN_CONFLICT, current)
            else ->
                BundleSignerTrustResult(BundleSignerTrustAction.PERSISTENCE_FAILURE, null)
        }
    }

    /**
     * Rotates a pin only when the previously accepted fingerprint still matches.
     * The caller must obtain explicit user approval before invoking this method.
     */
    fun rotateKey(
        sourceId: String,
        expectedCurrentFingerprint: String?,
        newFingerprint: String?,
    ): BundleSignerTrustResult {
        val expected = normalizeFingerprint(expectedCurrentFingerprint)
        val replacement = normalizeFingerprint(newFingerprint)
        if (!isValidSourceId(sourceId) || expected == null || replacement == null ||
            expected == replacement
        ) {
            return BundleSignerTrustResult(
                BundleSignerTrustAction.INVALID_FINGERPRINT,
                pinnedFingerprint(sourceId),
            )
        }

        val current = pinnedFingerprint(sourceId)
        if (current != expected) {
            return BundleSignerTrustResult(BundleSignerTrustAction.PIN_CONFLICT, current)
        }

        val updated = runCatching {
            pinStore.compareAndSetPinnedFingerprint(
                sourceId = sourceId,
                expectedFingerprint = expected,
                newFingerprint = replacement,
            )
        }.getOrDefault(false)

        val latest = pinnedFingerprint(sourceId)
        return when {
            updated && latest == replacement ->
                BundleSignerTrustResult(BundleSignerTrustAction.KEY_ROTATION, latest)
            latest != null ->
                BundleSignerTrustResult(BundleSignerTrustAction.PIN_CONFLICT, latest)
            else ->
                BundleSignerTrustResult(BundleSignerTrustAction.PERSISTENCE_FAILURE, null)
        }
    }

    fun revokePin(sourceId: String): Boolean {
        if (!isValidSourceId(sourceId)) return false
        return runCatching { pinStore.removePinnedFingerprint(sourceId) }.getOrDefault(false)
    }

    private fun normalizeFingerprint(value: String?): String? {
        val normalized = value
            ?.replace(":", "")
            ?.trim()
            ?.uppercase(Locale.ROOT)
            ?: return null
        return normalized.takeIf(FINGERPRINT_PATTERN::matches)
    }

    private fun isValidSourceId(sourceId: String): Boolean =
        sourceId.isNotBlank() && sourceId.length <= MAX_SOURCE_ID_LENGTH

    private companion object {
        const val MAX_SOURCE_ID_LENGTH = 128
        val FINGERPRINT_PATTERN = Regex("[A-F0-9]{64}")
    }
}
