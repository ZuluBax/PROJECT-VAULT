package app.projectvault.android

import android.os.Bundle
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.projectvault.android.crypto.Argon2Params
import app.projectvault.android.crypto.Argon2id
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Times Argon2id on the device (ADR 0004). Skipped in normal test runs; run it with
 * `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.runBenchmarks=true
 *  -Pandroid.testInstrumentationRunnerArguments.class=app.projectvault.android.Argon2BenchmarkTest`
 * and read the results with `adb logcat -d -s PVBench`. Uses a dummy password: no real secret involved.
 */
@RunWith(AndroidJUnit4::class)
class Argon2BenchmarkTest {
    @Test fun benchmark() {
        val args: Bundle = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("runBenchmarks") == "true")
        val password = "benchmark password, not a real one".toByteArray()
        val salt = ByteArray(32) { 7 }
        val configs = listOf(
            Argon2Params(64 * 1024, 1, 1), Argon2Params(64 * 1024, 2, 1), Argon2Params(64 * 1024, 3, 1),
            Argon2Params(64 * 1024, 4, 1), Argon2Params(64 * 1024, 3, 4), Argon2Params(128 * 1024, 2, 1),
            Argon2Params(128 * 1024, 3, 1),
        )
        Argon2id.deriveKey(password, salt, Argon2Params(16 * 1024, 1, 1)) // warm-up (JIT)
        for (p in configs) {
            val times = (1..3).map {
                val start = System.nanoTime()
                Argon2id.deriveKey(password, salt, p)
                (System.nanoTime() - start) / 1_000_000
            }
            Log.i("PVBench", "m=${p.memoryKiB / 1024}MiB t=${p.iterations} p=${p.parallelism} ms=$times median=${times.sorted()[1]}")
        }
        val rt = Runtime.getRuntime()
        Log.i("PVBench", "heapMax=${rt.maxMemory() / 1048576}MiB")
    }
}
