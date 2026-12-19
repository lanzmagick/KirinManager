package com.lanzmagick.kirinmanager.patch.api

/** Declarative metadata for a patch. This type never contains executable code. */
data class PatchDescriptor(
    val id: String,
    val targetPackage: String,
    val name: String,
    val description: String,
    val version: String,
    val supportedAppVersions: Set<String> = emptySet(),
    val dependencies: Set<String> = emptySet(),
    val enabledByDefault: Boolean = false,
    val conflicts: Set<String> = emptySet(),
    val category: String = "General",
    val author: String = "",
    val changelog: String = "",
    val compatibility: PatchCompatibility? = null,
    val options: List<PatchOptionDefinition> = emptyList(),
)
