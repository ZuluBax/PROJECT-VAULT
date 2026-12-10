import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure Kotlin/JVM module: no Android APIs, so its tests run on the PC in seconds.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    api(project(":core:totp"))
    implementation(project(":core:crypto"))
    // JSON reading for Aegis/2FAS imports (tree API only; the library already ships in the app).
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}

// Optional compatibility run against Aegis's own example files (kept outside this repo, GPL-3.0).
tasks.withType<Test>().configureEach {
    System.getenv("AEGIS_SAMPLES")?.let { environment("AEGIS_SAMPLES", it) }
    testLogging { showStandardStreams = true }
}
