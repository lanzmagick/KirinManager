package com.lanzmagick.kirinmanager.patch.api

enum class PatchApkType {
    APK_FILE,
    SPLIT_APK_SET,
}

enum class PatchFormFactor {
    PHONE,
    TABLET,
    TV,
}

data class PatchCompatibility(
    val minVersionCode: Long? = null,
    val maxVersionCode: Long? = null,
    val versionNames: Set<String> = emptySet(),
    val signerSha256: Set<String> = emptySet(),
    val minAndroidSdk: Int? = null,
    val maxAndroidSdk: Int? = null,
    val supportedAbis: Set<String> = emptySet(),
    val supportedApkTypes: Set<PatchApkType> = emptySet(),
    val supportedFormFactors: Set<PatchFormFactor> = emptySet(),
)

/**
 * Facts inspected from the original APK and the device that will run the patch.
 * Unknown values stay null/empty and never silently satisfy a declared constraint.
 */
data class PatchTargetContext(
    val packageName: String,
    val versionName: String,
    val versionCode: Long?,
    val signerSha256: Set<String>,
    val androidSdk: Int,
    val supportedAbis: Set<String>,
    val apkType: PatchApkType?,
    val formFactor: PatchFormFactor?,
)

enum class PatchCompatibilityState {
    COMPATIBLE,
    INCOMPATIBLE,
    INDETERMINATE,
}

data class PatchCompatibilityResult(
    val state: PatchCompatibilityState,
    val reasons: List<String>,
) {
    val isCompatible: Boolean
        get() = state == PatchCompatibilityState.COMPATIBLE
}
