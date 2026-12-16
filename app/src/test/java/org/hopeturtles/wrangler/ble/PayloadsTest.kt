package org.hopeturtles.wrangler.ble

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Vectors packed with Python's struct, matching device/src/net/ble_commands.py. */
class PayloadsTest {
    private fun hex(s: String): ByteArray = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test fun coords_e7() {
        // struct.pack("<ii", 508534611, -14149322)
        assertArrayEquals(hex("539f4f1e361928ff"), Payloads.coordsE7(50.8534611, -1.4149322))
        assertNull(Payloads.coordsE7(91.0, 0.0))
        assertNull(Payloads.coordsE7(0.0, -180.5))
        assertNull(Payloads.coordsE7(Double.NaN, 0.0))
    }

    @Test fun result_payloads() {
        assertEquals(1725800000L, Payloads.journeyId(hex("409edd66")))   // struct.pack("<I", 1725800000)
        assertEquals(4000000000L, Payloads.journeyId(hex("00286bee")))  // > i32 max stays positive
        assertNull(Payloads.journeyId(ByteArray(3)))
        assertEquals(true, Payloads.arrivalStamped(hex("01")))
        assertEquals(false, Payloads.arrivalStamped(hex("00")))
        assertNull(Payloads.arrivalStamped(ByteArray(0)))
        val p = Payloads.latLon(hex("539f4f1e361928ff"))!!
        assertEquals(50.8534611, p.lat, 1e-9); assertEquals(-1.4149322, p.lon, 1e-9)
    }

    @Test fun gps_stamp() {
        // struct.pack("<BHB", 0, 7, 1): queued, 7th stamp this boot, with a position
        assertEquals(StampOk(queued = true, stampsSession = 7, hasPosition = true), Payloads.stampOk(hex("00070001")))
        // struct.pack("<BHB", 1, 300, 0): handed to the sender, no fix
        assertEquals(StampOk(queued = false, stampsSession = 300, hasPosition = false), Payloads.stampOk(hex("012c0100")))
        assertNull(Payloads.stampOk(hex("000700")))
        assertEquals(NotStamped.CLOCK_NOT_SET, Payloads.notStampedReason(hex("01")))
        assertEquals(NotStamped.NO_FIX_NO_VALUES, Payloads.notStampedReason(hex("03")))
        assertEquals(NotStamped.OTHER, Payloads.notStampedReason(hex("ff")))
        assertEquals(NotStamped.OTHER, Payloads.notStampedReason(ByteArray(0)))
    }

    @Test fun time_set() {
        assertArrayEquals(hex("8002e668"), Payloads.unixTime(1759904384))   // struct.pack("<I", 1759904384)
        assertArrayEquals(hex("00286bee"), Payloads.unixTime(4000000000))   // past i32 max
        assertEquals(true, Payloads.rtcChipWritten(hex("01")))
        assertEquals(false, Payloads.rtcChipWritten(hex("00")))
        assertNull(Payloads.rtcChipWritten(ByteArray(0)))
    }

    @Test fun tz_offset() {
        assertArrayEquals(hex("3c00"), Payloads.tzOffset(60))      // struct.pack("<h", 60)
        assertArrayEquals(hex("b6fe"), Payloads.tzOffset(-330))
    }

    @Test fun sail_calibration() {
        assertEquals(0.7, Payloads.calRepeat(hex("0700"))!!, 1e-9)        // struct.pack("<h", 7)
        assertNull(Payloads.calRepeat(hex("ff7f")))
        assertEquals(-123, Payloads.calOffset(hex("85ff")))
        assertNull(Payloads.calOffset(hex("ff7f")))
        // struct.pack("<hhh", 290, -289, -10)
        val s = Payloads.calSwing(hex("2201dffef6ff"))!!
        assertEquals(29.0, s.plusDeg!!, 1e-9); assertEquals(-28.9, s.minusDeg!!, 1e-9); assertEquals(-1.0, s.backDeg!!, 1e-9)
        assertNull(s.problem)
        assertNull(SwingCheck(-30.0, 30.0, 1.0).problem)                  // sensor the other way up
        assertEquals(SwingProblem.NOT_SETTLED, SwingCheck(30.0, null, null).problem)
        assertEquals(SwingProblem.NOT_FOLLOWING, SwingCheck(0.2, -0.1, 0.0).problem)
        assertEquals(SwingProblem.NOT_FOLLOWING, SwingCheck(30.0, 28.0, 0.0).problem)
        assertEquals(SwingProblem.WRONG_DISTANCE, SwingCheck(30.0, -12.0, 0.0).problem)
        assertEquals(SwingProblem.NOT_BACK, SwingCheck(30.0, -30.0, 6.0).problem)
    }

    @Test fun wifi_credentials() {
        // <B> ssid_len, ssid, password — "Home" / "pw1"
        assertArrayEquals(hex("04486f6d65707731"), Payloads.wifiCredentials(" Home ", "pw1"))
        assertArrayEquals(hex("04486f6d65"), Payloads.wifiCredentials("Home", ""))   // open network
        assertArrayEquals(hex("04c3a9c3a9"), Payloads.wifiCredentials("éé", ""))   // length in bytes (4), not chars (2)
        assertNull(Payloads.wifiCredentials("  ", "pw"))
        assertNull(Payloads.wifiCredentials("x".repeat(33), "pw"))
        assertNull(Payloads.wifiCredentials("Home", "p".repeat(64)))
        assertEquals(98, Payloads.wifiCredentials("s".repeat(32), "p".repeat(63))!!.size + 2)  // fits CMD_BUFFER 128
    }

    @Test fun ssid() {
        assertEquals("Home", Payloads.ssid("Home".toByteArray()))
        assertNull(Payloads.ssid(ByteArray(0)))                          // none saved
    }

    @Test fun compass() {
        assertArrayEquals(hex("56ff"), Payloads.compassOffset(-170))     // struct.pack("<h", -170)
        assertArrayEquals(hex("b400"), Payloads.compassOffset(400))      // clamped to 180
        assertEquals(-80, Payloads.northOffset(0, 80.0))                 // config.py's own example
        assertEquals(-80, Payloads.northOffset(-80, 0.4))                // already reads north: unchanged
        assertEquals(170, Payloads.northOffset(-170, 20.0))              // -190 wraps to 170
        assertEquals(-170, Payloads.northOffset(10, 180.0))
        assertEquals(10, Payloads.northOffset(5, 355.0))                 // heading just west of north
    }

    @Test fun sweeps() {
        assertEquals(225.3, Payloads.sweepWind(hex("cd08"))!!, 1e-9)
        assertNull(Payloads.sweepWind(hex("ffff")))                      // ended without a wind angle
        assertEquals(NavState.ARRIVAL, Payloads.sweepWrongState(hex("03")))
        assertNull(Payloads.sweepWrongState(hex("ff")))                  // autopilot off
        val b = Payloads.benchSweep(hex("cd08430550"))!!                 // struct.pack("<HHB", 2253, 1347, 80)
        assertEquals(225.3, b.windDeg!!, 1e-9); assertEquals(134.7, b.altWindDeg!!, 1e-9)
        assertEquals(80, b.confidencePct)
        assertNull(Payloads.benchSweep(hex("cd084305ff"))!!.confidencePct)
        assertNull(Payloads.benchSweep(hex("cd08")))
    }

    @Test fun secure_mode_refused() {
        assertTrue(Payloads.secureRefusedForBattery(hex("01")))
        assertFalse(Payloads.secureRefusedForBattery(hex("FF")))
        assertFalse(Payloads.secureRefusedForBattery(ByteArray(0)))
    }

    @Test fun u16() {
        assertArrayEquals(hex("7800"), Payloads.u16(120))
        assertArrayEquals(hex("b4"), Payloads.servoAngle(180))
        assertArrayEquals(hex("00"), Payloads.servoAngle(-5))
        assertArrayEquals(hex("b4"), Payloads.servoAngle(200))
    }

    @Test fun bench_settings() {
        assertArrayEquals(hex("43008813"), Payloads.benchSettings(67, 5000))   // 10° of 270, 5 s
        assertArrayEquals(hex("0100c800"), Payloads.benchSettings(0, 50))      // clamped
        assertArrayEquals(hex("08071027"), Payloads.benchSettings(9999, 99_999))
    }

    @Test fun power_test() {
        assertArrayEquals(hex("3c03"), Payloads.powerTest(60, 3))
        assertArrayEquals(hex("1401"), Payloads.powerTest(5, 0))       // clamped to 20 s, 1 round
        assertEquals(1280, Payloads.powerTestSeconds(hex("0005")))
        assertNull(Payloads.powerTestSeconds(hex("00")))
    }

    // Bytes from turtleOS ble_power_test.result_payload(): 60 s x 3, stopped
    // early; radio off, silent, 500 ms (a phone barged in), 10240 ms empty.
    @Test fun power_result() {
        val t = Payloads.powerResult(hex(
            "c05ae36a3c0304010000003c7500001500e6013d0f00010000459c00001600e6013c0f00" +
                "02f401faa000001900e0013b0f01020028ffffff7fffff0000ffff00"))!!
        assertEquals(1793284800L, t.finishedAt)
        assertEquals(60, t.blockS)
        assertEquals(3, t.rounds)
        assertTrue(t.aborted)
        assertEquals(4, t.rows.size)
        assertEquals(PowerMode.RADIO_OFF, t.rows[0].mode)
        assertEquals(30.012, t.rows[0].meanMa!!, 1e-9)
        assertEquals(40.005, t.silent!!.meanMa!!, 1e-9)
        val adv = t.rows[2]
        assertEquals(PowerMode.ADVERTISING, adv.mode)
        assertEquals(500, adv.intervalMs)
        assertEquals(41.21, adv.meanMa!!, 1e-9)
        assertEquals(0.025, adv.semMa!!, 1e-9)
        assertEquals(480, adv.samples)
        assertEquals(3.899, adv.batteryV!!, 1e-9)
        assertTrue(adv.disturbed)
        val empty = t.rows[3]
        assertEquals(10240, empty.intervalMs)
        assertNull(empty.meanMa)
        assertNull(empty.semMa)
        assertNull(empty.batteryV)
        assertFalse(empty.disturbed)

        val none = Payloads.powerResult(hex("0000000014010000"))!!
        assertNull(none.finishedAt)
        assertTrue(none.rows.isEmpty())
        assertNull(Payloads.powerResult(hex("00000000140101")))                  // short header
        assertNull(Payloads.powerResult(hex("000000001401010000")))              // row missing
    }
}
