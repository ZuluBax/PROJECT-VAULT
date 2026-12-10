package app.projectvault.android.totp

/**
 * Returns the current code, regenerating only when the time-step changes. The dashboard ticks every
 * second for the countdown, but the code itself changes once per period: this keeps the secret from
 * being copied (via the platform's SecretKeySpec) on every tick while a code is revealed.
 *
 * Not thread-safe: use one per account from the UI thread. Holds only the code (not the secret).
 */
class TotpCodeCache {
    private var counter = Long.MIN_VALUE
    private var code = ""

    /** How many times the underlying generator actually ran (for tests). */
    var generationCount = 0
        private set

    fun codeAt(parameters: TotpParameters, epochSeconds: Long): String {
        val step = Totp.counterAt(epochSeconds, parameters.periodSeconds)
        if (step != counter) {
            code = Totp.generate(parameters, epochSeconds)
            counter = step
            generationCount++
        }
        return code
    }
}
