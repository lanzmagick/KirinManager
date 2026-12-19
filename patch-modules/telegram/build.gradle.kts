plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
    sourceSets {
        main {
            kotlin.srcDir("google-play/src/main/kotlin")
            kotlin.srcDir("direct-download/src/main/kotlin")
        }
    }
}

dependencies {
    implementation(project(":core:patch-api"))
    testImplementation(kotlin("test"))
}
