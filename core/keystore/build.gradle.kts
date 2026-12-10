// Android library: Android Keystore + biometric key handling (Phase 4).
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "app.projectvault.android.keystore"
    // 37.2 = Android 17 QPR2 API surface; the current Compose libraries require at least 37.1.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        minSdk = 29
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // ASN.1 reading for key attestation (already shipped for Argon2id, so no new library in the app).
    implementation(libs.bouncycastle.prov)
    testImplementation(libs.junit)
    testImplementation(libs.bouncycastle.pkix) // builds fake certificate chains in unit tests only
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
