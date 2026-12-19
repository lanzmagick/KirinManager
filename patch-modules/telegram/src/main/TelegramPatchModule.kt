package com.lanzmagick.kirinmanager.patches.telegram

import com.lanzmagick.kirinmanager.patch.api.AppPatchModule
import com.lanzmagick.kirinmanager.patch.api.PatchModuleDescriptor
import com.lanzmagick.kirinmanager.patches.telegram.directdownload.TelegramDirectDownloadTarget
import com.lanzmagick.kirinmanager.patches.telegram.googleplay.TelegramGooglePlayTarget

/** One Gradle module, with exact package profiles kept separate by distribution. */
object TelegramPatchModule : AppPatchModule {
    override val descriptor = PatchModuleDescriptor(
        id = "telegram",
        displayName = "Telegram",
        targetProfileIds = setOf(
            TelegramGooglePlayTarget.profileId,
            TelegramDirectDownloadTarget.profileId,
        ),
    )
}
