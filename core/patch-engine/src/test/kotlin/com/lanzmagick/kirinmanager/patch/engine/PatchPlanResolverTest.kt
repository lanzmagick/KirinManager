package com.lanzmagick.kirinmanager.patch.engine

import com.lanzmagick.kirinmanager.patch.api.PatchApkType
import com.lanzmagick.kirinmanager.patch.api.PatchCompatibility
import com.lanzmagick.kirinmanager.patch.api.PatchDescriptor
import com.lanzmagick.kirinmanager.patch.api.PatchTargetContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PatchPlanResolverTest {
    private fun patch(
        id: String,
        dependencies: Set<String> = emptySet(),
        conflicts: Set<String> = emptySet(),
        versions: Set<String> = emptySet(),
    ) = PatchDescriptor(
        id = id,
        targetPackage = "com.example.video",
        name = id,
        description = "Test patch",
        version = "1.0.0",
        dependencies = dependencies,
        conflicts = conflicts,
        supportedAppVersions = versions,
    )

    @Test
    fun resolvesDependenciesBeforeSelectedPatch() {
        val dependency = patch("base")
        val selected = patch("feature", dependencies = setOf("base"))
        val result = PatchPlanResolver.resolve(
            listOf(selected, dependency), setOf("feature"), "com.example.video", "5.0.0",
        )
        assertTrue(result.isValid, result.errors.joinToString())
        assertEquals(listOf("base", "feature"), result.orderedPatches.map { it.id })
        assertEquals(setOf("base"), result.autoIncludedIds)
    }

    @Test
    fun rejectsDependencyCycles() {
        val first = patch("first", dependencies = setOf("second"))
        val second = patch("second", dependencies = setOf("first"))
        val result = PatchPlanResolver.resolve(
            listOf(first, second), setOf("first"), "com.example.video", "5.0.0",
        )
        assertFalse(result.isValid)
        assertTrue(result.errors.any { "cycle" in it })
    }

    @Test
    fun rejectsConflictingPatches() {
        val first = patch("first", conflicts = setOf("second"))
        val second = patch("second")
        val result = PatchPlanResolver.resolve(
            listOf(first, second), setOf("first", "second"), "com.example.video", "5.0.0",
        )
        assertFalse(result.isValid)
        assertTrue(result.errors.any { "conflict" in it })
    }

    @Test
    fun rejectsUnsupportedTargetVersion() {
        val patch = patch("new-only", versions = setOf("6.0.0"))
        val result = PatchPlanResolver.resolve(
            listOf(patch), setOf("new-only"), "com.example.video", "5.0.0",
        )
        assertFalse(result.isValid)
        assertTrue(result.errors.any { "does not support" in it })
    }

    @Test
    fun rejectsPatchForDifferentPackage() {
        val patch = patch("wrong").copy(targetPackage = "com.example.other")
        val result = PatchPlanResolver.resolve(
            listOf(patch), setOf("wrong"), "com.example.video", "5.0.0",
        )
        assertFalse(result.isValid)
        assertTrue(result.errors.any { "targets" in it })
    }

    @Test
    fun rejectsDuplicateIdsAcrossSources() {
        val patch = patch("same")
        val result = PatchPlanResolver.resolve(
            listOf(patch, patch.copy(name = "Duplicate")),
            setOf("same"),
            "com.example.video",
            "5.0.0",
        )
        assertFalse(result.isValid)
        assertTrue(result.errors.any { "provided more than once" in it })
    }

    @Test
    fun requiresDeviceContextWhenPatchDeclaresCompatibilityConstraints() {
        val constrained = patch("strict").copy(
            compatibility = PatchCompatibility(minVersionCode = 100L),
        )

        val withoutContext = PatchPlanResolver.resolve(
            listOf(constrained),
            setOf("strict"),
            "com.example.video",
            "5.0.0",
        )

        assertFalse(withoutContext.isValid)
        assertTrue(withoutContext.errors.any { "requires full APK/device compatibility context" in it })
    }

    @Test
    fun resolvesPatchWhenFullDeviceContextSatisfiesConstraints() {
        val constrained = patch("strict").copy(
            compatibility = PatchCompatibility(
                minVersionCode = 100L,
                maxVersionCode = 200L,
                supportedApkTypes = setOf(PatchApkType.APK_FILE),
            ),
        )
        val context = PatchTargetContext(
            packageName = "com.example.video",
            versionName = "5.0.0",
            versionCode = 150L,
            signerSha256 = emptySet(),
            androidSdk = 35,
            supportedAbis = setOf("arm64-v8a"),
            apkType = PatchApkType.APK_FILE,
            formFactor = null,
        )

        val result = PatchPlanResolver.resolve(
            listOf(constrained),
            setOf("strict"),
            context,
        )

        assertTrue(result.isValid, result.errors.joinToString())
    }

    @Test
    fun rejectsPatchWhenDeviceContextDoesNotSatisfyConstraints() {
        val constrained = patch("strict").copy(
            compatibility = PatchCompatibility(minVersionCode = 200L),
        )
        val context = PatchTargetContext(
            packageName = "com.example.video",
            versionName = "5.0.0",
            versionCode = 150L,
            signerSha256 = emptySet(),
            androidSdk = 35,
            supportedAbis = setOf("arm64-v8a"),
            apkType = PatchApkType.APK_FILE,
            formFactor = null,
        )

        val result = PatchPlanResolver.resolve(
            listOf(constrained),
            setOf("strict"),
            context,
        )

        assertFalse(result.isValid)
        assertTrue(result.errors.any { "below minimum" in it })
    }
}
