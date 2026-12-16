package org.hopeturtles.wrangler.ble

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Command payloads and the OK-result payloads the app reads back
 * (GATT contract v1 → Opcodes). Little-endian, like everything else.
 */
object Payloads {
    private fun le(n: Int): ByteBuffer = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
    private fun rd(b: ByteArray): ByteBuffer = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)

    /** DEST_SET_COORDS `<ii>` lat/lon × 1e7. Null if out of range (the turtle would say BAD_VALUE). */
    fun coordsE7(lat: Double, lon: Double): ByteArray? {
        if (lat.isNaN() || lon.isNaN() || lat < -90 || lat > 90 || lon < -180 || lon > 180) return null
        return le(8).putInt((lat * 1e7).roundToInt()).putInt((lon * 1e7).roundToInt()).array()
    }

    /** JOURNEY_LIST `<B>` index, 0 = the newest ended journey. */
    fun journeyList(index: Int): ByteArray = byteArrayOf(index.coerceIn(0, 255).toByte())

    /** JOURNEY_TRACK `<IH>` journey id (0 = the open one), first point wanted. */
    fun journeyTrack(id: Long, start: Int): ByteArray =
        le(6).putInt(id.toInt()).putShort(start.coerceIn(0, 0xFFFF).toShort()).array()

    /** SERVO_SET_ANGLE `<B>` 0..180 (clamped). */
    fun servoAngle(deg: Int): ByteArray = byteArrayOf(deg.coerceIn(0, 180).toByte())

    /** TIME_SET `<I>` unix seconds, UTC. */
    fun unixTime(s: Long): ByteArray = le(4).putInt(s.toInt()).array()

    /** TIME_SET OK → `<B>` rtc_chip_written (false = system clock only, lost at the next boot). */
    fun rtcChipWritten(p: ByteArray): Boolean? = if (p.isEmpty()) null else p[0].toInt() != 0

    /**
     * WIFI_SET_CREDENTIALS `<B>` ssid_len, SSID, password (UTF-8). Null when
     * the SSID is empty or over 32 bytes, or the password over 63 bytes.
     */
    fun wifiCredentials(ssid: String, password: String): ByteArray? {
        val s = ssid.trim().toByteArray(Charsets.UTF_8)
        val p = password.toByteArray(Charsets.UTF_8)
        if (s.isEmpty() || s.size > 32 || p.size > 63) return null
        return byteArrayOf(s.size.toByte()) + s + p
    }

    /** WIFI_GET_SSID OK → the saved SSID; null = none saved. */
    fun ssid(p: ByteArray): String? = p.toString(Charsets.UTF_8).trim().ifEmpty { null }

    /** TIMEZONE_SET `<h>` minutes from UTC (−720..840). */
    fun tzOffset(min: Int): ByteArray = le(2).putShort(min.toShort()).array()

    /** SECURE_MODE_SET WRONG_STATE → `<B>` 1: turning on refused, RTC battery fault. */
    fun secureRefusedForBattery(p: ByteArray): Boolean = p.isNotEmpty() && p[0].toInt() == 1

    /** TELEMETRY_SET_INTERVAL `<H>` seconds. */
    fun u16(v: Int): ByteArray = le(2).putShort(v.toShort()).array()

    /** JOURNEY_START OK → `<I>` journey_id (unix seconds). */
    fun journeyId(p: ByteArray): Long? = if (p.size < 4) null else rd(p).int.toLong() and 0xFFFF_FFFFL

    /** JOURNEY_END OK → `<B>` arrival_stamped (false = no fix; the journey still ended). */
    fun arrivalStamped(p: ByteArray): Boolean? = if (p.isEmpty()) null else p[0].toInt() != 0

    /** GPS_STAMP OK → `<BHB>` committed_to, stamps_session, has_position. */
    fun stampOk(p: ByteArray): StampOk? {
        if (p.size < 4) return null
        val b = rd(p)
        val to = b.get().toInt() and 0xFF
        val n = b.short.toInt() and 0xFFFF
        return StampOk(queued = to == 0, stampsSession = n, hasPosition = (b.get().toInt() and 0xFF) != 0)
    }

    /** GPS_STAMP NOT_STAMPED → `<B>` reason. */
    fun notStampedReason(p: ByteArray): NotStamped =
        when (if (p.isEmpty()) -1 else p[0].toInt() and 0xFF) {
            1 -> NotStamped.CLOCK_NOT_SET
            2 -> NotStamped.GPS_OFF_NO_VALUES
            3 -> NotStamped.NO_FIX_NO_VALUES
            else -> NotStamped.OTHER
        }

    /** COMPASS_SET_OFFSET `<h>` degrees (clamped to −180..180). */
    fun compassOffset(deg: Int): ByteArray = le(2).putShort(deg.coerceIn(-180, 180).toShort()).array()

    /**
     * The offset that makes the current [headingDeg] read 0 (the bow points
     * at true north now): old offset − heading, wrapped to −180..180.
     */
    fun northOffset(currentOffset: Int, headingDeg: Double): Int {
        var o = Math.round(currentOffset - headingDeg).toInt() % 360
        if (o > 180) o -= 360
        if (o < -180) o += 360
        return o
    }

    // SAIL_CALIBRATE `<B>` steps.
    const val CAL_END = 0
    const val CAL_CENTRE = 1
    const val CAL_ZERO = 2
    const val CAL_SWING = 3

    /** CAL_CENTRE OK → `<h>` × 10: how far apart two arrivals at centre were; null = the sensor didn't settle. */
    fun calRepeat(p: ByteArray): Double? = if (p.size < 2) null else calX10(rd(p).short)

    /** CAL_ZERO OK → `<h>` the saved sail_offset_deg; null = the sensor didn't settle, nothing saved. */
    fun calOffset(p: ByteArray): Int? =
        if (p.size < 2) null else rd(p).short.toInt().let { if (it == 0x7FFF) null else it }

    /** CAL_SWING OK → `<hhh>` sail angle × 10 at +30°, −30° and back at centre. */
    fun calSwing(p: ByteArray): SwingCheck? {
        if (p.size < 6) return null
        val b = rd(p)
        return SwingCheck(calX10(b.short), calX10(b.short), calX10(b.short))
    }

    private fun calX10(v: Short): Double? = if (v.toInt() == 0x7FFF) null else v / 10.0

    /** NAV_LUFF_SWEEP OK → `<H>` wind × 10; null = `0xFFFF`, the sweep ended without a wind angle. */
    fun sweepWind(p: ByteArray): Double? {
        if (p.size < 2) return null
        val v = rd(p).short.toInt() and 0xFFFF
        return if (v == 0xFFFF) null else v / 10.0
    }

    /** NAV_LUFF_SWEEP WRONG_STATE → `<B>` nav state; null = `0xFF`, the autopilot is off. */
    fun sweepWrongState(p: ByteArray): NavState? =
        if (p.isEmpty() || p[0].toInt() and 0xFF == 0xFF) null
        else NavState.entries.getOrElse(p[0].toInt() and 0xFF) { NavState.UNKNOWN }

    /** SERVO_BENCH_SWEEP OK → `<HHB>` wind × 10, alternate wind × 10, confidence %. */
    fun benchSweep(p: ByteArray): BenchSweep? {
        if (p.size < 5) return null
        val b = rd(p)
        fun x10(v: Int) = if (v == 0xFFFF) null else v / 10.0
        val wind = x10(b.short.toInt() and 0xFFFF)
        val alt = x10(b.short.toInt() and 0xFFFF)
        val conf = (b.get().toInt() and 0xFF).takeIf { it != 0xFF }
        return BenchSweep(wind, alt, conf)
    }

    /** SERVO_BENCH_SWEEP settings `<HH>` (turtleOS 2.6.5): step in tenths of a
     *  degree on the 0..180 full-travel scale (1–1800), hold per position in ms (200–10000). */
    fun benchSettings(stepX10: Int, holdMs: Int): ByteArray =
        le(4).putShort(stepX10.coerceIn(1, 1800).toShort()).putShort(holdMs.coerceIn(200, 10_000).toShort()).array()

    /** BLE_POWER_TEST `<BB>` seconds per block (20–255), rounds (1–10). */
    fun powerTest(blockS: Int, rounds: Int): ByteArray =
        byteArrayOf(blockS.coerceIn(20, 255).toByte(), rounds.coerceIn(1, 10).toByte())

    /** BLE_POWER_TEST OK → `<H>` seconds the test takes. */
    fun powerTestSeconds(p: ByteArray): Int? = if (p.size < 2) null else rd(p).short.toInt() and 0xFFFF

    /** BLE_POWER_RESULT OK → header `<IBBBB>` + n × row `<BHiHHHB>`; null if short. */
    fun powerResult(p: ByteArray): PowerTest? {
        if (p.size < 8) return null
        val b = rd(p)
        val finishedAt = b.int.toLong() and 0xFFFF_FFFFL
        val blockS = b.get().toInt() and 0xFF
        val rounds = b.get().toInt() and 0xFF
        val n = b.get().toInt() and 0xFF
        val flags = b.get().toInt() and 0xFF
        if (p.size < 8 + n * POWER_ROW) return null
        val rows = List(n) {
            val start = b.position()
            val mode = b.get().toInt() and 0xFF
            val iv = b.short.toInt() and 0xFFFF
            val mean = b.int
            val sem = b.short.toInt() and 0xFFFF
            val samples = b.short.toInt() and 0xFFFF
            val mv = b.short.toInt() and 0xFFFF
            val rowFlags = b.get().toInt() and 0xFF
            b.position(start + POWER_ROW)
            PowerRow(
                mode = PowerMode.entries.getOrElse(mode) { PowerMode.UNKNOWN },
                intervalMs = iv,
                meanMa = if (mean == 0x7FFFFFFF) null else mean / 1000.0,
                semMa = if (sem == 0xFFFF) null else sem / 1000.0,
                samples = samples,
                batteryV = if (mv == 0xFFFF) null else mv / 1000.0,
                disturbed = rowFlags and 1 != 0,
            )
        }
        return PowerTest(finishedAt.takeIf { it > 0 }, blockS, rounds, aborted = flags and 1 != 0, rows)
    }

    private const val POWER_ROW = 14

    /** DEST_SET_HERE OK → `<ii>` the stamped lat/lon × 1e7. */
    fun latLon(p: ByteArray): LatLon? {
        if (p.size < 8) return null
        val b = rd(p)
        return LatLon(b.int / 1e7, b.int / 1e7)
    }
}

/**
 * A GPS_STAMP that was recorded. [queued]: committed to the flash queue
 * (offline) rather than handed to the background sender. [hasPosition]
 * false: recorded without a fix (sensor values and time only).
 */
data class StampOk(val queued: Boolean, val stampsSession: Int, val hasPosition: Boolean)

/** Why GPS_STAMP recorded nothing (NOT_STAMPED payload, contract v1). */
enum class NotStamped(val why: String) {
    CLOCK_NOT_SET("turtle clock not set"),
    GPS_OFF_NO_VALUES("GPS is off and there are no sensor values"),
    NO_FIX_NO_VALUES("no GPS fix and no sensor values"),
    OTHER("the turtle was busy sampling — try again"),
}

/** BLE_POWER_RESULT row kinds, in the firmware's order. */
enum class PowerMode { RADIO_OFF, SILENT, ADVERTISING, UNKNOWN }

/**
 * One kind of block from the Bluetooth power test, pooled over its rounds.
 * [meanMa] keeps the INA219's raw sign like `Power.currentMa`: positive =
 * drawing from the battery, negative = charging (USB was plugged in, so
 * the test says nothing). [semMa] is the standard error of that mean.
 * [disturbed]: a phone connected during it.
 */
data class PowerRow(
    val mode: PowerMode, val intervalMs: Int, val meanMa: Double?, val semMa: Double?,
    val samples: Int, val batteryV: Double?, val disturbed: Boolean,
)

/** The last BLE_POWER_TEST, as BLE_POWER_RESULT returns it. [finishedAt]: unix s, null = clock not set. */
data class PowerTest(
    val finishedAt: Long?, val blockS: Int, val rounds: Int, val aborted: Boolean, val rows: List<PowerRow>,
) {
    /** The radio on but silent: what each advertising row is compared with. */
    val silent: PowerRow? get() = rows.firstOrNull { it.mode == PowerMode.SILENT }
}

enum class SwingProblem { NOT_SETTLED, NOT_FOLLOWING, WRONG_DISTANCE, NOT_BACK }

/** The calibration's check swing: the sail sensor with the servo 30° each side of centre, then back. */
data class SwingCheck(val plusDeg: Double?, val minusDeg: Double?, val backDeg: Double?) {
    val problem: SwingProblem? get() {
        if (plusDeg == null || minusDeg == null || backDeg == null) return SwingProblem.NOT_SETTLED
        val a = kotlin.math.abs(plusDeg)
        val b = kotlin.math.abs(minusDeg)
        return when {
            a < 5 || b < 5 || (plusDeg > 0) == (minusDeg > 0) -> SwingProblem.NOT_FOLLOWING
            a !in 22.0..38.0 || b !in 22.0..38.0 -> SwingProblem.WRONG_DISTANCE
            kotlin.math.abs(backDeg) > 3 -> SwingProblem.NOT_BACK
            else -> null
        }
    }
}

/** SERVO_BENCH_SWEEP result: the wind angle, the other side's, and how sure (0–100 %). */
data class BenchSweep(val windDeg: Double?, val altWindDeg: Double?, val confidencePct: Int?)
