package com.lanzmagick.kirinmanager.patch.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppTargetRegistryTest {
    @Test
    fun exposesTheFourPrimaryTargetsInPriorityOrder() {
        assertEquals(
            listOf(
                "com.google.android.youtube",
                "com.google.android.apps.youtube.music",
                "org.telegram.messenger",
                "com.instagram.android",
            ),
            AppTargetRegistry.primaryTargets.map(AppTargetProfile::packageName),
        )
    }

    @Test
    fun identifiesTelegramDistributionsAsSeparateProfiles() {
        val play = AppTargetRegistry.findByPackageName("org.telegram.messenger")
        val direct = AppTargetRegistry.findByPackageName("org.telegram.messenger.web")

        assertNotNull(play)
        assertNotNull(direct)
        assertEquals(play.logicalAppId, direct.logicalAppId)
        assertFalse(play.id == direct.id)
        assertTrue(play.isPrimary)
        assertFalse(direct.isPrimary)
    }

    @Test
    fun matchesOnlyExactPackageNames() {
        assertNotNull(AppTargetRegistry.findByPackageName("com.google.android.youtube"))
        assertNull(AppTargetRegistry.findByPackageName("com.google.android.youtube.beta"))
        assertNull(AppTargetRegistry.findByPackageName("YouTube"))
        assertNull(AppTargetRegistry.findByPackageName(" com.google.android.youtube"))
    }

    @Test
    fun recognizesAllInitialTargetProfiles() {
        assertEquals(
            listOf("YouTube", "YouTube Music", "Telegram", "Instagram"),
            AppTargetRegistry.primaryTargets.map(AppTargetProfile::displayName),
        )
    }
}
