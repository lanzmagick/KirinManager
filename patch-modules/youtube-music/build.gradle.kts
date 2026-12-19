plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
    sourceSets {
        main {
            kotlin.srcDir("src/main")
        }
    }
}

dependencies {
    implementation(project(":core:patch-api"))
    testImplementation(kotlin("test"))
}
