package com.lanzmagick.kirinmanager.patch

import com.lanzmagick.kirinmanager.patch.api.AppTargetIds
import com.lanzmagick.kirinmanager.patch.api.AppTargetRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TargetPatchModuleRegistryTest {
    @Test
    fun registersEveryInitialTargetModule() {
        assertEquals(
            listOf("youtube", "youtube-music", "telegram", "instagram"),
            TargetPatchModuleRegistry.modules.map { it.descriptor.id },
        )
        assertTrue(TargetPatchModuleRegistry.validationErrors.isEmpty())
    }

    @Test
    fun resolvesEachPrimaryTargetToItsOwnModule() {
        assertEquals(
            "youtube",
            TargetPatchModuleRegistry.findByPackageName("com.google.android.youtube")
                ?.descriptor?.id,
        )
        assertEquals(
            "youtube-music",
            TargetPatchModuleRegistry.findByPackageName("com.google.android.apps.youtube.music")
                ?.descriptor?.id,
        )
        assertEquals(
            "telegram",
            TargetPatchModuleRegistry.findByPackageName("org.telegram.messenger")
                ?.descriptor?.id,
        )
        assertEquals(
            "instagram",
            TargetPatchModuleRegistry.findByPackageName("com.instagram.android")
                ?.descriptor?.id,
        )
    }

    @Test
    fun telegramVariantsUseTheSameModuleButKeepSeparateTargetProfiles() {
        val play = TargetPatchModuleRegistry.findByPackageName("org.telegram.messenger")
        val direct = TargetPatchModuleRegistry.findByPackageName("org.telegram.messenger.web")

        assertNotNull(play)
        assertNotNull(direct)
        assertSame(play, direct)
        assertEquals(
            setOf(AppTargetIds.TELEGRAM_PLAY, AppTargetIds.TELEGRAM_DIRECT),
            play.descriptor.targetProfileIds,
        )
        assertEquals("telegram-play", AppTargetRegistry.findByPackageName("org.telegram.messenger")?.id)
        assertEquals("telegram-direct", AppTargetRegistry.findByPackageName("org.telegram.messenger.web")?.id)
    }

    @Test
    fun unknownPackagesDoNotResolveToAnyPatchModule() {
        assertNull(TargetPatchModuleRegistry.findByPackageName("com.example.unknown"))
    }
}
