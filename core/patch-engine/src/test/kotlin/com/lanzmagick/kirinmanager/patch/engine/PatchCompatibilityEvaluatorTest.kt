package com.lanzmagick.kirinmanager.patch.engine

import com.lanzmagick.kirinmanager.patch.api.PatchApkType
import com.lanzmagick.kirinmanager.patch.api.PatchCompatibility
import com.lanzmagick.kirinmanager.patch.api.PatchCompatibilityState
import com.lanzmagick.kirinmanager.patch.api.PatchDescriptor
import com.lanzmagick.kirinmanager.patch.api.PatchFormFactor
import com.lanzmagick.kirinmanager.patch.api.PatchTargetContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PatchCompatibilityEvaluatorTest {
    private val target = PatchTargetContext(
        packageName = "com.google.android.youtube",
        versionName = "20.10.42",
        versionCode = 20_104_200L,
        signerSha256 = setOf("A".repeat(64)),
        androidSdk = 35,
        supportedAbis = setOf("arm64-v8a", "armeabi-v7a"),
        apkType = PatchApkType.APK_FILE,
        formFactor = PatchFormFactor.PHONE,
    )

    private fun patch(
        compatibility: PatchCompatibility? = null,
        targetPackage: String = "com.google.android.youtube",
    ) = PatchDescriptor(
        id = "youtube.test",
        targetPackage = targetPackage,
        name = "Test",
        description = "Compatibility test",
        version = "1",
        compatibility = compatibility,
    )

    @Test
    fun acceptsTargetWhenEveryDeclaredConstraintMatches() {
        val result = PatchCompatibilityEvaluator.evaluate(
            patch(
                PatchCompatibility(
                    minVersionCode = 20_000_000L,
                    maxVersionCode = 21_000_000L,
                    versionNames = setOf("20.10.42"),
                    signerSha256 = setOf("A".repeat(64)),
                    minAndroidSdk = 26,
                    maxAndroidSdk = 36,
                    supportedAbis = setOf("arm64-v8a"),
                    supportedApkTypes = setOf(PatchApkType.APK_FILE),
                    supportedFormFactors = setOf(PatchFormFactor.PHONE),
                ),
            ),
            target,
        )

        assertEquals(PatchCompatibilityState.COMPATIBLE, result.state, result.reasons.joinToString())
    }

    @Test
    fun rejectsDifferentPackageEvenWithoutOptionalConstraints() {
        val result = PatchCompatibilityEvaluator.evaluate(
            patch(targetPackage = "com.instagram.android"),
            target,
        )

        assertEquals(PatchCompatibilityState.INCOMPATIBLE, result.state)
        assertTrue(result.reasons.any { "Package mismatch" in it })
    }

    @Test
    fun rejectsUnsupportedVersionCode() {
        val result = PatchCompatibilityEvaluator.evaluate(
            patch(PatchCompatibility(minVersionCode = 20_500_000L)),
            target,
        )

        assertEquals(PatchCompatibilityState.INCOMPATIBLE, result.state)
        assertTrue(result.reasons.any { "below minimum" in it })
    }

    @Test
    fun rejectsSignerMismatch() {
        val result = PatchCompatibilityEvaluator.evaluate(
            patch(PatchCompatibility(signerSha256 = setOf("B".repeat(64)))),
            target,
        )

        assertEquals(PatchCompatibilityState.INCOMPATIBLE, result.state)
        assertTrue(result.reasons.any { "signing certificate" in it })
    }

    @Test
    fun treatsMissingRequiredSignerAsIndeterminateInsteadOfCompatible() {
        val missingSigner = target.copy(signerSha256 = emptySet())
        val result = PatchCompatibilityEvaluator.evaluate(
            patch(PatchCompatibility(signerSha256 = setOf("A".repeat(64)))),
            missingSigner,
        )

        assertEquals(PatchCompatibilityState.INDETERMINATE, result.state)
        assertTrue(result.reasons.isNotEmpty())
    }

    @Test
    fun rejectsUnsupportedAbiAndFormFactor() {
        val result = PatchCompatibilityEvaluator.evaluate(
            patch(
                PatchCompatibility(
                    supportedAbis = setOf("x86_64"),
                    supportedFormFactors = setOf(PatchFormFactor.TABLET),
                ),
            ),
            target,
        )

        assertEquals(PatchCompatibilityState.INCOMPATIBLE, result.state)
        assertTrue(result.reasons.any { "ABI" in it })
        assertTrue(result.reasons.any { "form factor" in it })
    }

    @Test
    fun rejectsUnexpectedAdditionalSignerCertificate() {
        val multipleSigners = target.copy(
            signerSha256 = setOf("A".repeat(64), "B".repeat(64)),
        )
        val result = PatchCompatibilityEvaluator.evaluate(
            patch(PatchCompatibility(signerSha256 = setOf("A".repeat(64)))),
            multipleSigners,
        )

        assertEquals(PatchCompatibilityState.INCOMPATIBLE, result.state)
    }

    @Test
    fun treatsMissingRequiredInputMetadataAsIndeterminate() {
        val incomplete = target.copy(apkType = null, formFactor = null)
        val result = PatchCompatibilityEvaluator.evaluate(
            patch(
                PatchCompatibility(
                    supportedApkTypes = setOf(PatchApkType.APK_FILE),
                    supportedFormFactors = setOf(PatchFormFactor.PHONE),
                ),
            ),
            incomplete,
        )

        assertEquals(PatchCompatibilityState.INDETERMINATE, result.state)
    }
}
