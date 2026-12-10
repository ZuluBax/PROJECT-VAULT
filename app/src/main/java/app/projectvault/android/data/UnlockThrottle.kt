package app.projectvault.android.data

/**
 * Slows down password guessing in the app (threat model R3). The first [FREE_ATTEMPTS] failures
 * cost nothing extra; after that each failure means a wait of 30 s, doubling, capped at 15 min.
 * The count is stored, so restarting the app doesn't reset it. Argon2id (~1 s per guess) is the
 * main protection; this only stops rapid guessing on the phone itself.
 *
 * Known limit: moving the phone's clock FORWARD skips the wait. Moving it back doesn't help.
 */
class UnlockThrottle(private val store: Store, private val clockMillis: () -> Long) {
    interface Store {
        var failures: Int
        var lastFailureAtMillis: Long
    }

    fun secondsToWait(): Long {
        val delay = delaySecondsFor(store.failures)
        if (delay == 0L) return 0
        val elapsed = (clockMillis() - store.lastFailureAtMillis).coerceAtLeast(0) / 1000
        return (delay - elapsed).coerceAtLeast(0)
    }

    fun recordFailure() {
        store.failures = (store.failures + 1).coerceAtMost(1000)
        store.lastFailureAtMillis = clockMillis()
    }

    fun failureCount(): Int = store.failures

    fun recordSuccess() {
        store.failures = 0
        store.lastFailureAtMillis = 0
    }

    private fun delaySecondsFor(failures: Int): Long {
        if (failures < FREE_ATTEMPTS) return 0
        val doublings = (failures - FREE_ATTEMPTS).coerceAtMost(10)
        return (BASE_DELAY_SECONDS shl doublings).coerceAtMost(MAX_DELAY_SECONDS)
    }

    companion object {
        const val FREE_ATTEMPTS = 5
        private const val BASE_DELAY_SECONDS = 30L
        private const val MAX_DELAY_SECONDS = 15 * 60L
    }
}
