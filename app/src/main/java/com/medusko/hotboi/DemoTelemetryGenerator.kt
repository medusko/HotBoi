package com.medusko.hotboi

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Generates realistic, smoothly drifting SFP+ / XGS-PON optical and dual-core CPU telemetry
 * so testers and evaluators can explore HotBoi live without requiring physical SSH gateway hardware.
 */
object DemoTelemetryGenerator {

    private val lock = Any()
    private var stepCounter = 0
    private var lastOpticC = 46.4
    private var lastCpu0C = 58.8
    private var lastCpu1C = 56.9
    private var lastRxDbm = -22.1
    private var lastTxDbm = 4.3
    private var lastBiasMa = 19.2
    private var lastPingMs = 6.8

    private fun formatTimestamp(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return sdf.format(Date(epochMs))
    }

    private fun round1(value: Double): Double = (value * 10.0).roundToInt() / 10.0

    /**
     * Generates a pre-populated historical series ending near [nowEpochMs] so charts render
     * populated immediately upon entering Live Demo Mode.
     */
    fun generateSeedHistory(
        count: Int = 24,
        intervalMs: Long = 60_000L,
        nowEpochMs: Long = System.currentTimeMillis()
    ): List<TelemetrySample> = synchronized(lock) {
        val safeCount = count.coerceIn(1, 200)
        val result = ArrayList<TelemetrySample>(safeCount)
        val startEpoch = nowEpochMs - (safeCount.toLong() * intervalMs)
        for (i in 0 until safeCount) {
            result.add(generateSampleAtLocked(startEpoch + (i.toLong() * intervalMs)))
        }
        result
    }

    /**
     * Generates the next live simulated telemetry sample with smooth thermal drift and realistic jitter.
     */
    fun nextSample(nowEpochMs: Long = System.currentTimeMillis()): TelemetrySample = synchronized(lock) {
        generateSampleAtLocked(nowEpochMs)
    }

    private fun generateSampleAtLocked(epochMs: Long): TelemetrySample {
        stepCounter++
        val wave = sin(stepCounter * 0.35)

        val targetOptic = 47.2 + (wave * 2.4)
        lastOpticC = (lastOpticC + (targetOptic - lastOpticC) * 0.35 + Random.nextDouble(-0.4, 0.45))
            .coerceIn(42.0, 56.5)

        val targetCpu0 = 59.5 + (wave * 3.1)
        lastCpu0C = (lastCpu0C + (targetCpu0 - lastCpu0C) * 0.4 + Random.nextDouble(-0.6, 0.65))
            .coerceIn(52.0, 69.5)

        lastCpu1C = (lastCpu0C - 1.6 + Random.nextDouble(-0.7, 0.7))
            .coerceIn(50.0, 68.0)

        lastRxDbm = (lastRxDbm + Random.nextDouble(-0.12, 0.12)).coerceIn(-23.2, -21.0)
        lastTxDbm = (lastTxDbm + Random.nextDouble(-0.05, 0.05)).coerceIn(3.9, 4.7)
        lastBiasMa = (19.0 + (lastOpticC - 45.0) * 0.18 + Random.nextDouble(-0.15, 0.15))
            .coerceIn(17.5, 22.5)
        lastPingMs = (6.8 + Random.nextDouble(-1.2, 1.9)).coerceIn(4.2, 14.5)

        return TelemetrySample(
            timestamp = formatTimestamp(epochMs),
            opticTemp = round1(lastOpticC),
            cpu0Temp = round1(lastCpu0C),
            cpu1Temp = round1(lastCpu1C),
            ploam = "State O5.1 (Connected)",
            rxPower = round1(lastRxDbm),
            txPower = round1(lastTxDbm),
            biasMa = round1(lastBiasMa),
            pingMs = round1(lastPingMs)
        )
    }
}
