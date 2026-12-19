package com.lanzmagick.kirinmanager.patch.api

/**
 * Stable identifiers for the app distributions supported by KirinManager.
 * Package names and display labels remain owned by [AppTargetRegistry].
 */
object AppTargetIds {
    const val YOUTUBE_PLAY = "youtube-play"
    const val YOUTUBE_MUSIC_PLAY = "youtube-music-play"
    const val TELEGRAM_PLAY = "telegram-play"
    const val TELEGRAM_DIRECT = "telegram-direct"
    const val INSTAGRAM_PLAY = "instagram-play"
}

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
 * This registry does not claim that a patch exists or that a version is compatible.
 */
object AppTargetRegistry {
    val profiles: List<AppTargetProfile> = listOf(
        AppTargetProfile(
            id = AppTargetIds.YOUTUBE_PLAY,
            logicalAppId = "youtube",
            displayName = "YouTube",
            packageName = "com.google.android.youtube",
            variantLabel = "Google Play build",
            isPrimary = true,
        ),
        AppTargetProfile(
            id = AppTargetIds.YOUTUBE_MUSIC_PLAY,
            logicalAppId = "youtube-music",
            displayName = "YouTube Music",
            packageName = "com.google.android.apps.youtube.music",
            variantLabel = "Google Play build",
            isPrimary = true,
        ),
        AppTargetProfile(
            id = AppTargetIds.TELEGRAM_PLAY,
            logicalAppId = "telegram",
            displayName = "Telegram",
            packageName = "org.telegram.messenger",
            variantLabel = "Google Play build",
            isPrimary = true,
        ),
        AppTargetProfile(
            id = AppTargetIds.INSTAGRAM_PLAY,
            logicalAppId = "instagram",
            displayName = "Instagram",
            packageName = "com.instagram.android",
            variantLabel = "Google Play build",
            isPrimary = true,
        ),
        AppTargetProfile(
            id = AppTargetIds.TELEGRAM_DIRECT,
            logicalAppId = "telegram",
            displayName = "Telegram",
            packageName = "org.telegram.messenger.web",
            variantLabel = "Official direct-download build",
            isPrimary = false,
        ),
    )

    private val profilesByPackageName: Map<String, AppTargetProfile> =
        profiles.associateBy(AppTargetProfile::packageName)

    val primaryTargets: List<AppTargetProfile> = profiles.filter(AppTargetProfile::isPrimary)

    fun findByPackageName(packageName: String): AppTargetProfile? =
        profilesByPackageName[packageName]

    fun findById(profileId: String): AppTargetProfile? =
        profiles.firstOrNull { it.id == profileId }
}
