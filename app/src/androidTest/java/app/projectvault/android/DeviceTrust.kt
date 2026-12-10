package app.projectvault.android

/**
 * Whether THIS test device should be judged trustworthy by the app's hardware attestation.
 * Lets the integrity tests run correctly on stock phones, rooted/unlocked test phones and emulators alike.
 * A device is only expected to pass if its bootloader is locked and verified boot is green and it isn't an emulator.
 */
object DeviceTrust {
    private fun prop(name: String): String = try {
        val p = Runtime.getRuntime().exec(arrayOf("getprop", name))
        p.inputStream.bufferedReader().readText().trim().also { p.waitFor() }
    } catch (_: Exception) { "" }

    val isEmulator: Boolean by lazy {
        android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.FINGERPRINT.contains("emulator") ||
            android.os.Build.PRODUCT.startsWith("sdk_gphone") || android.os.Build.HARDWARE.contains("ranchu") ||
            android.os.Build.HARDWARE.contains("goldfish")
    }

    /** True only for a genuinely stock, locked, verified-boot device that can produce hardware attestation. */
    val shouldBeTrusted: Boolean by lazy {
        !isEmulator &&
            prop("ro.boot.flash.locked") == "1" &&
            prop("ro.boot.verifiedbootstate").lowercase() == "green" &&
            prop("ro.boot.vbmeta.device_state").lowercase() != "unlocked"
    }
}
