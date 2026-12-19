package com.lanzmagick.kirinmanager.patch.engine

import com.lanzmagick.kirinmanager.patch.api.PatchCompatibilityResult
import com.lanzmagick.kirinmanager.patch.api.PatchCompatibilityState
import com.lanzmagick.kirinmanager.patch.api.PatchDescriptor
import com.lanzmagick.kirinmanager.patch.api.PatchTargetContext
import java.util.Locale

/** Evaluates a patch against inspected APK identity and current device capabilities. */
object PatchCompatibilityEvaluator {
    fun evaluate(
        patch: PatchDescriptor,
        target: PatchTargetContext,
    ): PatchCompatibilityResult {
        val incompatible = mutableListOf<String>()
        val indeterminate = mutableListOf<String>()
        val constraints = patch.compatibility

        if (target.packageName != patch.targetPackage) {
            incompatible += "Package mismatch: expected ${patch.targetPackage}, found ${target.packageName}."
        }

        if (constraints == null) {
            return PatchCompatibilityResult(
                state = if (incompatible.isEmpty()) PatchCompatibilityState.COMPATIBLE
                else PatchCompatibilityState.INCOMPATIBLE,
                reasons = incompatible,
            )
        }

        constraints.minVersionCode?.let { minimum ->
            val actual = target.versionCode
            when {
                actual == null -> indeterminate += "APK version code is unavailable; minimum is $minimum."
                actual < minimum -> incompatible += "APK version code $actual is below minimum $minimum."
            }
        }

        constraints.maxVersionCode?.let { maximum ->
            val actual = target.versionCode
            when {
                actual == null -> indeterminate += "APK version code is unavailable; maximum is $maximum."
                actual > maximum -> incompatible += "APK version code $actual exceeds maximum $maximum."
            }
        }

        if (constraints.versionNames.isNotEmpty()) {
            when {
                target.versionName.isBlank() -> indeterminate += "APK version name is unavailable."
                target.versionName !in constraints.versionNames ->
                    incompatible += "APK version '${target.versionName}' is not in the supported version list."
            }
        }

        if (constraints.signerSha256.isNotEmpty()) {
            val expected = constraints.signerSha256.map { it.uppercase(Locale.ROOT) }.toSet()
            val actual = target.signerSha256.map { it.uppercase(Locale.ROOT) }.toSet()
            when {
                actual.isEmpty() -> indeterminate += "APK signing certificate could not be verified."
                actual.any { it !in expected } ->
                    incompatible += "One or more APK signing certificates do not match an allowed SHA-256 fingerprint."
            }
        }

        constraints.minAndroidSdk?.let { minimum ->
            if (target.androidSdk < minimum) {
                incompatible += "Android SDK ${target.androidSdk} is below required SDK $minimum."
            }
        }

        constraints.maxAndroidSdk?.let { maximum ->
            if (target.androidSdk > maximum) {
                incompatible += "Android SDK ${target.androidSdk} is above maximum SDK $maximum."
            }
        }

        if (constraints.supportedAbis.isNotEmpty()) {
            when {
                target.supportedAbis.isEmpty() -> indeterminate += "Device ABI information is unavailable."
                target.supportedAbis.intersect(constraints.supportedAbis).isEmpty() ->
                    incompatible += "No supported device ABI matches this patch."
            }
        }

        if (constraints.supportedApkTypes.isNotEmpty()) {
            when (val actual = target.apkType) {
                null -> indeterminate += "APK input type is unavailable."
                else -> if (actual !in constraints.supportedApkTypes) {
                    incompatible += "APK input type $actual is not supported."
                }
            }
        }

        if (constraints.supportedFormFactors.isNotEmpty()) {
            when (val actual = target.formFactor) {
                null -> indeterminate += "Device form factor is unavailable."
                else -> if (actual !in constraints.supportedFormFactors) {
                    incompatible += "Device form factor $actual is not supported."
                }
            }
        }

        return when {
            incompatible.isNotEmpty() -> PatchCompatibilityResult(
                PatchCompatibilityState.INCOMPATIBLE,
                incompatible + indeterminate,
            )
            indeterminate.isNotEmpty() -> PatchCompatibilityResult(
                PatchCompatibilityState.INDETERMINATE,
                indeterminate,
            )
            else -> PatchCompatibilityResult(PatchCompatibilityState.COMPATIBLE, emptyList())
        }
    }
}
