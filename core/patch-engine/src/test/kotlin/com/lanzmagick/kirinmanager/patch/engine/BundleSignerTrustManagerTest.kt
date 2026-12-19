package com.lanzmagick.kirinmanager.patch.engine

import com.lanzmagick.kirinmanager.patch.api.BundleSignerPinStore
import com.lanzmagick.kirinmanager.patch.api.PatchBundleDescriptor
import com.lanzmagick.kirinmanager.patch.api.PatchBundleInspectionResult
import com.lanzmagick.kirinmanager.patch.api.PatchBundlePayload
import com.lanzmagick.kirinmanager.patch.api.PatchBundleTrustState
import com.lanzmagick.kirinmanager.patch.api.PatchCatalog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BundleSignerTrustManagerTest {
    private val firstFingerprint = "A".repeat(64)
    private val rotatedFingerprint = "B".repeat(64)

    private class FakePinStore : BundleSignerPinStore {
        private val pins = mutableMapOf<String, String>()

        override fun getPinnedFingerprint(sourceId: String): String? = pins[sourceId]

        override fun compareAndSetPinnedFingerprint(
            sourceId: String,
            expectedFingerprint: String?,
            newFingerprint: String,
        ): Boolean {
            if (pins[sourceId] != expectedFingerprint) return false
            pins[sourceId] = newFingerprint
            return true
        }

        override fun removePinnedFingerprint(sourceId: String): Boolean =
            pins.remove(sourceId) != null
    }

    private fun inspection(
        signer: String = firstFingerprint,
        state: PatchBundleTrustState = PatchBundleTrustState.TRUST_REQUIRED,
    ) = PatchBundleInspectionResult(
        state = state,
        bundle = PatchBundleDescriptor(
            id = "youtube.test",
            name = "YouTube test",
            version = "1.0.0",
            patchApiVersion = 1,
            catalog = PatchCatalog(schemaVersion = 1, name = "Test", patches = emptyList()),
            payloads = listOf(PatchBundlePayload("payload/test.bin", 1L, "C".repeat(64))),
        ),
        signerFingerprint = signer,
        errors = emptyList(),
    )

    @Test
    fun inspectionNeverCreatesFirstUseTrustAutomatically() {
        val manager = BundleSignerTrustManager(FakePinStore())

        assertEquals(
            PatchBundleTrustState.TRUST_REQUIRED,
            manager.inspectTrustState("source-a", inspection()),
        )
        assertNull(manager.pinnedFingerprint("source-a"))
    }

    @Test
    fun firstUseTrustRequiresValidFingerprintAndOnlyPinsOnce() {
        val manager = BundleSignerTrustManager(FakePinStore())

        val first = manager.trustFirstUse("source-a", firstFingerprint.lowercase())
        assertEquals(BundleSignerTrustAction.TRUST_FIRST_USE, first.action)
        assertEquals(firstFingerprint, first.pinnedFingerprint)

        val second = manager.trustFirstUse("source-a", rotatedFingerprint)
        assertEquals(BundleSignerTrustAction.PIN_CONFLICT, second.action)
        assertEquals(firstFingerprint, manager.pinnedFingerprint("source-a"))
    }

    @Test
    fun acceptsOnlyThePinnedSignerAndRejectsAChangedSigner() {
        val manager = BundleSignerTrustManager(FakePinStore())
        manager.trustFirstUse("source-a", firstFingerprint)

        assertEquals(
            PatchBundleTrustState.TRUSTED,
            manager.inspectTrustState("source-a", inspection()),
        )
        assertEquals(
            PatchBundleTrustState.REJECTED,
            manager.inspectTrustState("source-a", inspection(rotatedFingerprint)),
        )
    }

    @Test
    fun rejectsInspectionThatWasAlreadyRejectedOrMalformed() {
        val manager = BundleSignerTrustManager(FakePinStore())
        manager.trustFirstUse("source-a", firstFingerprint)

        val rejected = inspection(state = PatchBundleTrustState.REJECTED)
        assertEquals(
            PatchBundleTrustState.REJECTED,
            manager.inspectTrustState("source-a", rejected),
        )
        assertEquals(
            PatchBundleTrustState.REJECTED,
            manager.inspectTrustState("source-a", inspection(signer = "bad")),
        )
    }

    @Test
    fun keyRotationUsesCompareAndSetAgainstPreviousSigner() {
        val manager = BundleSignerTrustManager(FakePinStore())
        manager.trustFirstUse("source-a", firstFingerprint)

        val staleRotation = manager.rotateKey(
            sourceId = "source-a",
            expectedCurrentFingerprint = rotatedFingerprint,
            newFingerprint = "D".repeat(64),
        )
        assertEquals(BundleSignerTrustAction.PIN_CONFLICT, staleRotation.action)
        assertEquals(firstFingerprint, manager.pinnedFingerprint("source-a"))

        val approvedRotation = manager.rotateKey(
            sourceId = "source-a",
            expectedCurrentFingerprint = firstFingerprint,
            newFingerprint = rotatedFingerprint,
        )
        assertEquals(BundleSignerTrustAction.KEY_ROTATION, approvedRotation.action)
        assertEquals(rotatedFingerprint, manager.pinnedFingerprint("source-a"))
    }

    @Test
    fun rejectsInvalidFingerprintAndInvalidSourceId() {
        val manager = BundleSignerTrustManager(FakePinStore())

        assertEquals(
            BundleSignerTrustAction.INVALID_FINGERPRINT,
            manager.trustFirstUse("source-a", "not a fingerprint").action,
        )
        assertEquals(
            BundleSignerTrustAction.INVALID_FINGERPRINT,
            manager.trustFirstUse(" ", firstFingerprint).action,
        )
        assertFalse(manager.revokePin(" "))
        assertEquals(
            PatchBundleTrustState.REJECTED,
            manager.inspectTrustState(" ", inspection()),
        )
    }

    @Test
    fun revokeRemovesOnlyTheRequestedSourcePin() {
        val manager = BundleSignerTrustManager(FakePinStore())
        manager.trustFirstUse("source-a", firstFingerprint)
        manager.trustFirstUse("source-b", rotatedFingerprint)

        assertTrue(manager.revokePin("source-a"))
        assertNull(manager.pinnedFingerprint("source-a"))
        assertEquals(rotatedFingerprint, manager.pinnedFingerprint("source-b"))
    }
}
