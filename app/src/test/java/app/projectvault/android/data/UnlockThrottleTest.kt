package app.projectvault.android.data

import org.junit.Assert.assertEquals
import org.junit.Test

class UnlockThrottleTest {
    private class MemoryStore : UnlockThrottle.Store {
        override var failures = 0
        override var lastFailureAtMillis = 0L
    }

    private var now = 1_000_000_000L
    private val store = MemoryStore()
    private val throttle = UnlockThrottle(store) { now }

    private fun fail(times: Int) = repeat(times) { throttle.recordFailure() }

    @Test fun firstFiveAttemptsAreFree() {
        fail(4)
        assertEquals(0, throttle.secondsToWait())
        fail(1)
        assertEquals(30, throttle.secondsToWait())
    }

    @Test fun delayDoublesAndIsCapped() {
        fail(6)
        assertEquals(60, throttle.secondsToWait())
        fail(1)
        assertEquals(120, throttle.secondsToWait())
        fail(20)
        assertEquals(15 * 60, throttle.secondsToWait())
    }

    @Test fun waitCountsDown() {
        fail(5)
        now += 20_000
        assertEquals(10, throttle.secondsToWait())
        now += 10_000
        assertEquals(0, throttle.secondsToWait())
    }

    @Test fun successResets() {
        fail(7)
        throttle.recordSuccess()
        assertEquals(0, throttle.secondsToWait())
        assertEquals(0, store.failures)
    }

    /** Survives restarting the app: the count lives in the store, not in memory. */
    @Test fun persistsAcrossInstances() {
        fail(5)
        assertEquals(30, UnlockThrottle(store) { now }.secondsToWait())
    }

    /** Setting the clock back must not shorten the wait. */
    @Test fun clockMovedBackwardsDoesNotHelp() {
        fail(5)
        now -= 3_600_000
        assertEquals(30, throttle.secondsToWait())
    }
}
