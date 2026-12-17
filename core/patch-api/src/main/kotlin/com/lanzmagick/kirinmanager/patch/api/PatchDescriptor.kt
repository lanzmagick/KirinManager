package com.lanzmagick.kirinmanager.patch.api

/**
 * Metadata describing a patch for a target Android package.
 * This descriptor does not contain executable patch code.
 */
data class PatchDescriptor(
    val id: String,
    val targetPackage: String,
    val name: String,
    val description: String,
    val version: String,
    val supportedAppVersions: Set<String> = emptySet(),
    val dependencies: Set<String> = emptySet(),
    val enabledByDefault: Boolean = false,
)
