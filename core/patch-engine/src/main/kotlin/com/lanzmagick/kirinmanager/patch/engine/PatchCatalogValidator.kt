package com.lanzmagick.kirinmanager.patch.engine

import com.lanzmagick.kirinmanager.patch.api.PatchDescriptor
import com.lanzmagick.kirinmanager.patch.api.PatchOptionValidator

/** Validates relationships inside one catalog without executing patch code. */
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
            if (patch.category.isBlank()) errors += "$prefix.category must not be blank"
            if (patch.dependencies.any { it.isBlank() }) {
                errors += "$prefix.dependencies must not contain blank IDs"
            }
            if (patch.conflicts.any { it.isBlank() }) {
                errors += "$prefix.conflicts must not contain blank IDs"
            }
            if (patch.id in patch.dependencies) errors += "$prefix cannot depend on itself"
            if (patch.id in patch.conflicts) errors += "$prefix cannot conflict with itself"

            patch.compatibility?.let { compatibility ->
                val minVersionCode = compatibility.minVersionCode
                val maxVersionCode = compatibility.maxVersionCode
                val minAndroidSdk = compatibility.minAndroidSdk
                val maxAndroidSdk = compatibility.maxAndroidSdk

                if (minVersionCode != null && minVersionCode < 0L) {
                    errors += "$prefix.compatibility.minVersionCode must not be negative"
                }
                if (maxVersionCode != null && maxVersionCode < 0L) {
                    errors += "$prefix.compatibility.maxVersionCode must not be negative"
                }
                if (minVersionCode != null && maxVersionCode != null &&
                    minVersionCode > maxVersionCode
                ) {
                    errors += "$prefix.compatibility has an inverted version-code range"
                }
                if (minAndroidSdk != null && minAndroidSdk < 1) {
                    errors += "$prefix.compatibility.minAndroidSdk must be positive"
                }
                if (maxAndroidSdk != null && maxAndroidSdk < 1) {
                    errors += "$prefix.compatibility.maxAndroidSdk must be positive"
                }
                if (minAndroidSdk != null && maxAndroidSdk != null &&
                    minAndroidSdk > maxAndroidSdk
                ) {
                    errors += "$prefix.compatibility has an inverted Android SDK range"
                }
                if (compatibility.signerSha256.any { !it.matches(Regex("[A-Fa-f0-9]{64}")) }) {
                    errors += "$prefix.compatibility contains an invalid signer fingerprint"
                }
            }

            errors += PatchOptionValidator.validateDefinitions(patch.options).errors.map {
                "$prefix: $it"
            }
        }

        val declaredIds = patches.mapNotNull { it.id.takeIf(String::isNotBlank) }.toSet()
        patches.forEachIndexed { index, patch ->
            patch.dependencies.filter { it !in declaredIds }.forEach { dependency ->
                errors += "patches[$index] has unknown dependency '$dependency'"
            }
            patch.conflicts.filter { it !in declaredIds }.forEach { conflict ->
                errors += "patches[$index] has unknown conflict '$conflict'"
            }
        }
        return errors.distinct()
    }
}
