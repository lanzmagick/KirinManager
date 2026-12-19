pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "KirinManager"

include(":app")
include(":core:patch-api")
include(":core:patch-engine")
include(":patch-modules:youtube")
include(":patch-modules:youtube-music")
include(":patch-modules:telegram")
include(":patch-modules:instagram")
