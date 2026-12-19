package com.lanzmagick.kirinmanager.data

import android.content.Context
import com.lanzmagick.kirinmanager.patch.api.PatchBundleInspectionResult
import com.lanzmagick.kirinmanager.patch.api.PatchBundleTrustState
import com.lanzmagick.kirinmanager.patch.engine.BundleSignerTrustManager
import com.lanzmagick.kirinmanager.patch.engine.BundleSignerTrustResult
import com.lanzmagick.kirinmanager.patch.engine.PatchBundleArchiveInspector
import java.io.File

/**
 * Android-facing bridge for bundle inspection and source-key trust decisions.
 *
 * This repository does not install bundles, extract payloads, or execute code.
 * UI callers must pass an explicit confirmation flag after a user action.
 */
class PatchBundleRepository(context: Context) {
    private val sourceRepository = PatchSourceRepository(context.applicationContext)
    private val pinStore = SharedPreferencesBundleSignerPinStore(context)
    private val trustManager = BundleSignerTrustManager(pinStore)

    fun inspectCandidateForTrust(archiveFile: File, sourceId: String): PatchBundleInspectionResult {
        if (!hasSource(sourceId)) {
            return rejected("The selected patch source no longer exists.")
        }
        return PatchBundleArchiveInspector.inspect(archiveFile)
    }

    fun inspect(archiveFile: File, sourceId: String): PatchBundleInspectionResult {
        if (!hasSource(sourceId)) {
            return rejected("The selected patch source no longer exists.")
        }
        val expectedFingerprint = trustManager.pinnedFingerprint(sourceId)
        val inspection = PatchBundleArchiveInspector.inspect(
            archiveFile = archiveFile,
            expectedSignerFingerprint = expectedFingerprint,
        )

        if (inspection.state == PatchBundleTrustState.REJECTED) return inspection
        val trustState = trustManager.inspectTrustState(sourceId, inspection)
        return inspection.copy(state = trustState)
    }

    fun trustFirstUse(
        sourceId: String,
        inspection: PatchBundleInspectionResult,
        confirmedByUser: Boolean,
    ): BundleSignerTrustResult {
        if (!hasSource(sourceId)) {
            return BundleSignerTrustResult(
                action = com.lanzmagick.kirinmanager.patch.engine.BundleSignerTrustAction.SOURCE_NOT_FOUND,
                pinnedFingerprint = null,
            )
        }
        if (!confirmedByUser) {
            return BundleSignerTrustResult(
                action = com.lanzmagick.kirinmanager.patch.engine.BundleSignerTrustAction.USER_CONFIRMATION_REQUIRED,
                pinnedFingerprint = trustManager.pinnedFingerprint(sourceId),
            )
        }
        if (inspection.state != PatchBundleTrustState.TRUST_REQUIRED ||
            inspection.bundle == null ||
            inspection.errors.isNotEmpty()
        ) {
            return BundleSignerTrustResult(
                action = com.lanzmagick.kirinmanager.patch.engine.BundleSignerTrustAction.INVALID_FINGERPRINT,
                pinnedFingerprint = trustManager.pinnedFingerprint(sourceId),
            )
        }
        return trustManager.trustFirstUse(sourceId, inspection.signerFingerprint)
    }

    fun rotateSigner(
        sourceId: String,
        inspection: PatchBundleInspectionResult,
        expectedCurrentFingerprint: String,
        confirmedByUser: Boolean,
    ): BundleSignerTrustResult {
        if (!hasSource(sourceId)) {
            return BundleSignerTrustResult(
                action = com.lanzmagick.kirinmanager.patch.engine.BundleSignerTrustAction.SOURCE_NOT_FOUND,
                pinnedFingerprint = null,
            )
        }
        if (!confirmedByUser) {
            return BundleSignerTrustResult(
                action = com.lanzmagick.kirinmanager.patch.engine.BundleSignerTrustAction.USER_CONFIRMATION_REQUIRED,
                pinnedFingerprint = trustManager.pinnedFingerprint(sourceId),
            )
        }
        if (inspection.state != PatchBundleTrustState.TRUST_REQUIRED ||
            inspection.bundle == null ||
            inspection.errors.isNotEmpty()
        ) {
            return BundleSignerTrustResult(
                action = com.lanzmagick.kirinmanager.patch.engine.BundleSignerTrustAction.INVALID_FINGERPRINT,
                pinnedFingerprint = trustManager.pinnedFingerprint(sourceId),
            )
        }
        return trustManager.rotateKey(
            sourceId = sourceId,
            expectedCurrentFingerprint = expectedCurrentFingerprint,
            newFingerprint = inspection.signerFingerprint,
        )
    }

    fun revokeSigner(sourceId: String): Boolean {
        if (!hasSource(sourceId)) return false
        return trustManager.revokePin(sourceId)
    }

    private fun hasSource(sourceId: String): Boolean =
        sourceId.isNotBlank() && sourceRepository.getSources().any { it.id == sourceId }

    private fun rejected(message: String) = PatchBundleInspectionResult(
        state = PatchBundleTrustState.REJECTED,
        bundle = null,
        signerFingerprint = null,
        errors = listOf(message),
    )
}
