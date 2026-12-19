package com.lanzmagick.kirinmanager.patch

import com.lanzmagick.kirinmanager.patch.api.AppPatchModule
import com.lanzmagick.kirinmanager.patch.api.AppTargetRegistry
import com.lanzmagick.kirinmanager.patch.api.PatchModuleValidator
import com.lanzmagick.kirinmanager.patches.instagram.InstagramPatchModule
import com.lanzmagick.kirinmanager.patches.telegram.TelegramPatchModule
import com.lanzmagick.kirinmanager.patches.youtube.YouTubePatchModule
import com.lanzmagick.kirinmanager.patches.youtubemusic.YouTubeMusicPatchModule

object TargetPatchModuleRegistry {
    val modules: List<AppPatchModule> = listOf(
        YouTubePatchModule,
        YouTubeMusicPatchModule,
        TelegramPatchModule,
        InstagramPatchModule,
    )

    val validationErrors: List<String> = PatchModuleValidator.validate(modules)

    private val modulesByPackageName: Map<String, AppPatchModule> =
        if (validationErrors.isNotEmpty()) {
            emptyMap()
        } else {
            buildMap {
                val profilesById = AppTargetRegistry.profiles.associateBy { it.id }
                modules.forEach { module ->
                    module.descriptor.targetProfileIds.forEach { profileId ->
                        profilesById[profileId]?.let { profile ->
                            put(profile.packageName, module)
                        }
                    }
                }
            }
        }

    fun findByPackageName(packageName: String): AppPatchModule? =
        modulesByPackageName[packageName]
}
