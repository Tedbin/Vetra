package dev.tedbin.vetra.feature.settings

import dev.tedbin.vetra.core.model.Argon2BenchmarkReport
import dev.tedbin.vetra.core.model.KdfPreset
import org.junit.Assert.assertEquals
import org.junit.Test

class Argon2BenchmarkTest {
    @Test
    fun recommendFromMeasuredMsTargetsOneSecondAndSelectsPreset() {
        val fastDevice = Argon2DeviceBenchmarker.recommendFromMeasuredMs(
            measuredMsPerIteration = 120L,
            memoryMiB = 64,
            parallelism = 2,
            targetMs = 1000L,
        )
        assertEquals(8, fastDevice.recommendedIterations)
        assertEquals(KdfPreset.Argon2idHigh, fastDevice.recommendedPreset)
        assertEquals(960L, fastDevice.estimatedUnlockMs)

        val slowerDevice = Argon2DeviceBenchmarker.recommendFromMeasuredMs(
            measuredMsPerIteration = 450L,
            memoryMiB = 64,
            parallelism = 2,
            targetMs = 1000L,
        )
        assertEquals(2, slowerDevice.recommendedIterations)
        assertEquals(KdfPreset.Argon2idBalanced, slowerDevice.recommendedPreset)
    }

    @Test
    fun fromNativeReportMapsRustArgon2BenchmarkCleanly() {
        val report = Argon2BenchmarkReport(
            memoryBytes = 64L * 1024L * 1024L,
            parallelism = 2,
            measuredMsPerIteration = 200L,
            recommendedIterations = 5L,
            estimatedUnlockMs = 1000L,
        )
        val mapped = Argon2DeviceBenchmarker.fromNativeReport(report, targetMs = 1000L)
        assertEquals(64, mapped.memoryMiB)
        assertEquals(2, mapped.parallelism)
        assertEquals(5, mapped.recommendedIterations)
        assertEquals(1000L, mapped.estimatedUnlockMs)
        assertEquals(KdfPreset.Argon2idHigh, mapped.recommendedPreset)
    }
}
