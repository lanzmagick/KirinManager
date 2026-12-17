plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":core:patch-api"))
    implementation("com.google.code.gson:gson:2.11.0")
    testImplementation(kotlin("test"))
}
