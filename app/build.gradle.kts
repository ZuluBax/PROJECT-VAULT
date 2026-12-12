import com.android.build.api.artifact.SingleArtifact
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.projectvault.android"
    // 37.2 = Android 17 QPR2 API surface; the current Compose libraries require at least 37.1.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // Permanent once the app is first uploaded to Google Play. Can still change before then (see ADR 0009).
        applicationId = "app.projectvault.android"
        minSdk = 29
        targetSdk = 37
        versionCode = 11
        versionName = "0.9.0-beta.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Release signing (Phase 8). The key and its password live OUTSIDE the repo and outside Google
    // Drive; ~/.gradle/gradle.properties points to them with `projectvault.signing=<path>/keystore.properties`.
    // Without that property (e.g. on another PC) release builds are simply left unsigned.
    val signingProps = providers.gradleProperty("projectvault.signing").orNull
        ?.let { file(it) }?.takeIf { it.isFile }
        ?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }
    signingConfigs {
        if (signingProps != null) {
            create("release") {
                storeFile = file(signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
                enableV1Signing = false // minSdk 29: v2+ only
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true // BuildConfig.DEBUG decides whether the root check blocks (release) or warns (debug)
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }
}

dependencies {
    implementation(project(":core:vault"))
    implementation(project(":core:keystore"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process) // app-wide "went to background" signal for auto-lock
    implementation(libs.androidx.biometric)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.compose)
    implementation(libs.zxing.cpp)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    constraints {
        // CVE-2026-102554 (GHSA-xxph-c9ww-hj94): Guava < 33.7.2 deserialisation memory exhaustion. Pulled in by
        // CameraX. Not reachable here (the app never deserialises Java objects), but the fix costs nothing.
        implementation("com.google.guava:guava:33.8.0-android") { because("CVE-2026-102554, fixed in 33.7.2") }
    }

    testImplementation(libs.junit)
    androidTestImplementation(project(":core:crypto")) // Argon2 benchmark on real hardware
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.espresso)
    androidTestImplementation(libs.androidx.test.espresso.intents) // stands in for the system file picker
}

// ---------------------------------------------------------------------------------------------
// Manifest security gate (threat model R12, R13, R14). Runs on the FINAL merged manifest, so it
// also catches permissions or exported components that a library adds behind our back.
// ---------------------------------------------------------------------------------------------
abstract class VerifyManifestSecurity : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    @get:Input
    abstract val allowedPermissions: SetProperty<String>

    @get:Input
    abstract val mainActivity: Property<String>

    /** Extra exported components allowed in THIS variant only (debug tooling). Empty for release. */
    @get:Input
    abstract val allowedExportedComponents: SetProperty<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun verify() {
        val ns = "http://schemas.android.com/apk/res/android"
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(mergedManifest.get().asFile)
        val problems = mutableListOf<String>()
        val pkg = doc.documentElement.getAttribute("package")

        fun Element.attr(name: String) = getAttributeNS(ns, name)
        fun elements(tag: String) = doc.getElementsByTagName(tag).let { list ->
            (0 until list.length).map { list.item(it) as Element }
        }

        // 1. Permissions: allow-list only. INTERNET gets its own message because it is the big one.
        for (perm in elements("uses-permission").map { it.attr("name") }) {
            val androidxInternal = perm == "$pkg.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
            when {
                perm == "android.permission.INTERNET" ->
                    problems += "INTERNET permission found. Project Vault must work offline; network access needs a separate security review (spec §8)."
                androidxInternal || perm in allowedPermissions.get() -> Unit
                else -> problems += "Permission not on the allow-list: $perm"
            }
        }

        // 2. No Android backup or device-to-device transfer of app data.
        val app = elements("application").single()
        if (app.attr("allowBackup") != "false") problems += "android:allowBackup must be false"
        if (app.attr("dataExtractionRules").isEmpty()) problems += "android:dataExtractionRules must be set"
        if (app.attr("usesCleartextTraffic") == "true") problems += "usesCleartextTraffic must not be true"

        // 3. Exported components: only our launcher activity, or system components that only the
        //    OS shell can reach (guarded by the DUMP permission, e.g. androidx.profileinstaller).
        for (tag in listOf("activity", "activity-alias", "service", "receiver", "provider")) {
            for (c in elements(tag).filter { it.attr("exported") == "true" }) {
                val name = c.attr("name")
                val systemOnly = c.attr("permission") == "android.permission.DUMP"
                val allowed = name == mainActivity.get() || name in allowedExportedComponents.get()
                if (!allowed && !systemOnly) problems += "Exported $tag not allowed: $name"
            }
        }

        report.get().asFile.writeText(if (problems.isEmpty()) "OK\n" else problems.joinToString("\n"))
        if (problems.isNotEmpty()) {
            throw GradleException("Manifest security check failed:\n - " + problems.joinToString("\n - "))
        }
    }
}

androidComponents {
    onVariants { variant ->
        val cap = variant.name.replaceFirstChar { it.uppercase() }
        val verify = tasks.register<VerifyManifestSecurity>("verify${cap}ManifestSecurity") {
            group = "verification"
            description = "Fails the build if the merged manifest breaks Project Vault's security rules."
            mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
            // Add a permission here ONLY with an approved reason. Phase 4 will add USE_BIOMETRIC.
            allowedPermissions.set(
                setOf(
                    "android.permission.CAMERA", // QR scanning (spec §6), asked for only when the user taps "Scan"
                    "android.permission.USE_BIOMETRIC", // fingerprint/face unlock (spec §2.3); a normal, no-prompt permission
                ),
            )
            mainActivity.set("app.projectvault.android.MainActivity")
            // Debug-only libraries (debugImplementation) export these for previews and UI tests.
            // They never exist in release builds, where this set is empty.
            allowedExportedComponents.set(
                if (variant.buildType == "debug") {
                    setOf("androidx.compose.ui.tooling.PreviewActivity", "androidx.activity.ComponentActivity")
                } else {
                    emptySet()
                },
            )
            report.set(layout.buildDirectory.file("reports/manifest-security/${variant.name}.txt"))
        }
        tasks.matching { it.name == "assemble$cap" || it.name == "check" }.configureEach { dependsOn(verify) }
    }
}
