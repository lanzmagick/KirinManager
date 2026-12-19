package com.lanzmagick.kirinmanager.patches.youtubemusic

import com.lanzmagick.kirinmanager.patch.api.AppPatchModule
import com.lanzmagick.kirinmanager.patch.api.AppTargetIds
import com.lanzmagick.kirinmanager.patch.api.PatchModuleDescriptor

object YouTubeMusicPatchModule : AppPatchModule {
    override val descriptor = PatchModuleDescriptor(
        id = "youtube-music",
        displayName = "YouTube Music",
        targetProfileIds = setOf(AppTargetIds.YOUTUBE_MUSIC_PLAY),
    )
}
