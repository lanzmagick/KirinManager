package com.lanzmagick.kirinmanager.patch.api

data class PatchBundlePayload(
    val path: String,
    val sizeBytes: Long,
    val sha256: String,
)

data class PatchBundleDescriptor(
    val id: String,
    val name: String,
    val version: String,
    val patchApiVersion: Int,
    val catalog: PatchCatalog,
    val payloads: List<PatchBundlePayload>,
)

enum class PatchBundleTrustState {
    TRUSTED,
    TRUST_REQUIRED,
    REJECTED,
}

data class PatchBundleInspectionResult(
    val state: PatchBundleTrustState,
    val bundle: PatchBundleDescriptor?,
    val signerFingerprint: String?,
    val errors: List<String>,
) {
    val isTrusted: Boolean
        get() = state == PatchBundleTrustState.TRUSTED && bundle != null && errors.isEmpty()

    val requiresUserTrust: Boolean
        get() = state == PatchBundleTrustState.TRUST_REQUIRED && bundle != null && errors.isEmpty()
}