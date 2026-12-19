package com.lanzmagick.kirinmanager.patch.api

/**
 * Describes one target-specific patch module.
 * A module may support more than one distribution, but every patch still
 * declares its exact target package through PatchDescriptor.targetPackage.
 */
data class PatchModuleDescriptor(
    val id: String,
    val displayName: String,
    val targetProfileIds: Set<String>,
    val patches: List<PatchDescriptor> = emptyList(),
)

interface AppPatchModule {
    val descriptor: PatchModuleDescriptor
}

/**
 * Checks module/profile boundaries. Payload and app-version compatibility
 * are validated later by the bundle and patch compatibility pipeline.
 */
object PatchModuleValidator {
    fun validate(
        modules: List<AppPatchModule>,
        profiles: List<AppTargetProfile> = AppTargetRegistry.profiles,
    ): List<String> {
        val errors = mutableListOf<String>()
        val profilesById = profiles.associateBy(AppTargetProfile::id)

        modules.groupBy { it.descriptor.id }
            .filterValues { it.size > 1 }
            .keys
            .sorted()
            .forEach { errors += "Duplicate patch module ID: $it" }

        val seenPatchIds = mutableSetOf<String>()

        modules.forEach { module ->
            val descriptor = module.descriptor

            if (descriptor.id.isBlank()) {
                errors += "Patch module ID must not be blank."
            }
            if (descriptor.displayName.isBlank()) {
                errors += "Patch module '" + descriptor.id + "' has a blank display name."
            }
            if (descriptor.targetProfileIds.isEmpty()) {
                errors += "Patch module '" + descriptor.id + "' does not declare a target profile."
            }

            val targetPackages = descriptor.targetProfileIds.mapNotNull { profileId ->
                profilesById[profileId]?.packageName ?: run {
                    errors += "Patch module '" + descriptor.id +
                        "' references unknown target profile '" + profileId + "'."
                    null
                }
            }.toSet()

            descriptor.patches.forEach { patch ->
                if (patch.id.isBlank()) {
                    errors += "Patch module '" + descriptor.id + "' contains a patch with a blank ID."
                } else if (!seenPatchIds.add(patch.id)) {
                    errors += "Duplicate patch ID across modules: " + patch.id
                }

                if (patch.targetPackage !in targetPackages) {
                    errors += "Patch '" + patch.id + "' targets '" + patch.targetPackage +
                        "', which is not declared by module '" + descriptor.id + "'."
                }
            }
        }

        return errors
    }
}
