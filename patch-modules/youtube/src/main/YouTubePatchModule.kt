package com.lanzmagick.kirinmanager.patches.youtube

import com.lanzmagick.kirinmanager.patch.api.AppPatchModule
import com.lanzmagick.kirinmanager.patch.api.AppTargetIds
import com.lanzmagick.kirinmanager.patch.api.PatchModuleDescriptor

object YouTubePatchModule : AppPatchModule {
    override val descriptor = PatchModuleDescriptor(
        id = "youtube",
        displayName = "YouTube",
        targetProfileIds = setOf(AppTargetIds.YOUTUBE_PLAY),
    )
}
