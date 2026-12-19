plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
    sourceSets {
        main {
            kotlin.srcDirs(
                "src/main",
                "google-play",
                "direct-download",
            )
        }
    }
}

dependencies {
    implementation(project(":core:patch-api"))
    testImplementation(kotlin("test"))
}
