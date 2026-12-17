package com.lanzmagick.kirinmanager.patch.engine

import com.lanzmagick.kirinmanager.patch.api.PatchDescriptor

/**
 * Side-effect-free validation for patch metadata.
 * This class does not decode, alter, or rebuild APK files.
 */
object PatchCatalogValidator {
    fun validate(patches: List<PatchDescriptor>): List<String> {
        val errors = mutableListOf<String>()
        val seenIds = mutableSetOf<String>()

        patches.forEachIndexed { index, patch ->
            val prefix = "patches[$index]"

            if (patch.id.isBlank()) {
                errors += "$prefix.id must not be blank"
            } else if (!seenIds.add(patch.id)) {
                errors += "$prefix.id is duplicated: " + patch.id
            }
            if (patch.targetPackage.isBlank()) errors += "$prefix.targetPackage must not be blank"
            if (patch.name.isBlank()) errors += "$prefix.name must not be blank"
            if (patch.version.isBlank()) errors += "$prefix.version must not be blank"
            if (patch.dependencies.any { it.isBlank() }) {
                errors += "$prefix.dependencies must not contain blank IDs"
            }
        }

        val declaredIds = patches.mapNotNull { it.id.takeIf(String::isNotBlank) }.toSet()
        patches.forEachIndexed { index, patch ->
            patch.dependencies.filter { it !in declaredIds }.forEach { dependency ->
                errors += "patches[$index] has unknown dependency '$dependency'"
            }
        }

        return errors
    }
}
