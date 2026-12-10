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
    // Argon2id only, via the lightweight API (not registered as a JCA provider), see ADR 0004.
    implementation(libs.bouncycastle.prov)
    testImplementation(libs.junit)
}
