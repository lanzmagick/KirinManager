package com.lanzmagick.kirinmanager.patch.api

/**
 * Identifies an app build by its exact Android package name.
 *
 * A display name is never used to infer compatibility. Different distributions
 * that use different package IDs are represented as separate profiles.
 */
data class AppTargetProfile(
    val id: String,
    val logicalAppId: String,
    val displayName: String,
    val packageName: String,
    val variantLabel: String,
    val isPrimary: Boolean,
)

/**
 * Canonical package identities for KirinManager's initial Android targets.
 *
 * This registry identifies app families only. It does not claim that a patch
 * exists or that a given app version is compatible with a patch.
 */
object AppTargetRegistry {
    val profiles: List<AppTargetProfile> = listOf(
        AppTargetProfile(
            id = "youtube-play",
            logicalAppId = "youtube",
            displayName = "YouTube",
            packageName = "com.google.android.youtube",
            variantLabel = "Google Play build",
            isPrimary = true,
        ),
        AppTargetProfile(
            id = "youtube-music-play",
            logicalAppId = "youtube-music",
            displayName = "YouTube Music",
            packageName = "com.google.android.apps.youtube.music",
            variantLabel = "Google Play build",
            isPrimary = true,
        ),
        AppTargetProfile(
            id = "telegram-play",
            logicalAppId = "telegram",
            displayName = "Telegram",
            packageName = "org.telegram.messenger",
            variantLabel = "Google Play build",
            isPrimary = true,
        ),
        AppTargetProfile(
            id = "instagram-play",
            logicalAppId = "instagram",
            displayName = "Instagram",
            packageName = "com.instagram.android",
            variantLabel = "Google Play build",
            isPrimary = true,
        ),
        AppTargetProfile(
            id = "telegram-direct",
            logicalAppId = "telegram",
            displayName = "Telegram",
            packageName = "org.telegram.messenger.web",
            variantLabel = "Official direct-download build",
            isPrimary = false,
        ),
    )

    private val profilesByPackageName: Map<String, AppTargetProfile> =
        profiles.associateBy(AppTargetProfile::packageName)

    /** Four main app targets, in the agreed development priority order. */
    val primaryTargets: List<AppTargetProfile> = profiles.filter(AppTargetProfile::isPrimary)

    /** Exact, case-sensitive Android package-name lookup. */
    fun findByPackageName(packageName: String): AppTargetProfile? =
        profilesByPackageName[packageName]
}
