package com.lanzmagick.kirinmanager.patches.instagram

import com.lanzmagick.kirinmanager.patch.api.AppPatchModule
import com.lanzmagick.kirinmanager.patch.api.AppTargetIds
import com.lanzmagick.kirinmanager.patch.api.PatchModuleDescriptor

object InstagramPatchModule : AppPatchModule {
    override val descriptor = PatchModuleDescriptor(
        id = "instagram",
        displayName = "Instagram",
        targetProfileIds = setOf(AppTargetIds.INSTAGRAM_PLAY),
    )
}
