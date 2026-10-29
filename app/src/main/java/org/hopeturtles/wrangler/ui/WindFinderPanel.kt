package org.hopeturtles.wrangler.ui

import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.hopeturtles.wrangler.ble.CommandResult
import org.hopeturtles.wrangler.ble.LatLon
import org.hopeturtles.wrangler.ble.Payloads
import org.hopeturtles.wrangler.ble.ResultCode
import org.hopeturtles.wrangler.ble.SweepState
import org.hopeturtles.wrangler.ble.TurtleTelemetry
import org.hopeturtles.wrangler.ui.theme.LocalWranglerPalette
import org.hopeturtles.wrangler.ui.theme.Wrangler
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** The busy label of "Find the Wind" (SERVO_BENCH_SWEEP with settings). */
const val FIND_WIND = "Find the wind"

/** Firmware's fixed time around the sweep: the move to the start (0.9 s) and the OLED's 0.5 s. */
private const val SWEEP_OVERHEAD_MS = 1_400L

/**
 * Starts SERVO_BENCH_SWEEP with settings ([Payloads.benchSettings]); the
 * caller waits [progressTimeoutMs] after IN_PROGRESS instead of 180 s.
 */
typealias FindWind = (stepX10: Int, holdMs: Int, progressTimeoutMs: Long, onResult: (CommandResult) -> Unit) -> Unit

/** A wind found this session: compass bearing of the luff axis, its other end, and how sure. */
private data class FoundWind(val bearing: Double, val other: Double, val confidencePct: Int?, val bowUp: Boolean)

/** Phone heading in degrees from north; [trueNorth] false = magnetic (no turtle fix to correct it). */
data class PhoneHeading(val deg: Double, val trueNorth: Boolean)

/**
 * This phone's compass (rotation vector), corrected to true north with the
 * declination at the TURTLE's position, never the phone's: the two are side
 * by side, and the app doesn't use the phone's location. The turtle's own
 * heading is true north (its compass offset), so the two compare directly.
 * Accurate with the phone held flat. Null without a rotation sensor.
 */
@Composable
fun rememberPhoneHeading(at: LatLon?): PhoneHeading? {
    val ctx = LocalContext.current
    var magnetic by remember { mutableStateOf<Double?>(null) }
    DisposableEffect(Unit) {
        val sm = ctx.getSystemService(SensorManager::class.java)
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (sm == null || sensor == null) return@DisposableEffect onDispose {}
        val rot = FloatArray(9)
        val ori = FloatArray(3)
        var smooth: Double? = null
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rot, e.values)
                SensorManager.getOrientation(rot, ori)
                val deg = (Math.toDegrees(ori[0].toDouble()) + 360) % 360
                // Light circular smoothing; publish only half-degree changes.
                val s = smooth?.let { (it + (((deg - it + 540) % 360) - 180) * 0.2 + 360) % 360 } ?: deg
                smooth = s
                val old = magnetic
                if (old == null || kotlin.math.abs(((s - old + 540) % 360) - 180) >= 0.5) magnetic = s
            }
            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
        }
        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(listener) }
    }
    // Declination changes slowly with place: a tenth of a degree of latitude/longitude is plenty.
    val key = at?.let { (it.lat * 10).roundToInt() to (it.lon * 10).roundToInt() }
    val decl = remember(key) {
        at?.let { GeomagneticField(it.lat.toFloat(), it.lon.toFloat(), 0f, System.currentTimeMillis())
            .declination.toDouble() }
    }
    return magnetic?.let { m -> PhoneHeading(if (decl != null) (m + decl + 360) % 360 else m, decl != null) }
}

/**
 * Diagnostics' wind-finder panel, for testing how well the luff sweep finds
 * the wind. A north-up compass circle with the turtle's heading (dark
 * needle), this phone's heading (pink marker on the ring, so the phone can
 * be lined up with the turtle), the sail (grey bar, live during the sweep
 * on turtleOS 2.6.5+) and, once found, the wind (green line; the faint
 * dashed one is the other end of the luff axis). Two sliders set the sweep:
 * the step between positions (1–20° of the servo's travel) and how long it
 * holds each one (1–10 s). "Find the Wind" runs it. The autopilot's own
 * sweep sits underneath.
 */
@Composable
fun WindFinderPanel(
    tel: TurtleTelemetry,
    enabled: Boolean,
    busy: String?,
    navWind: String?,
    findWind: FindWind,
    say: (String, Boolean) -> Unit,
    onNavSweep: () -> Unit,
) {
    val here = tel.position?.takeIf { it.hasFix }?.let { LatLon(it.lat!!, it.lon!!) }
    val phone = rememberPhoneHeading(here)
    val heading = tel.nav?.headingDeg
    val sail = tel.sail?.sailDeg
    var stepDeg by rememberSaveable { mutableFloatStateOf(10f) }
    var holdS by rememberSaveable { mutableFloatStateOf(5f) }
    var found by remember { mutableStateOf<FoundWind?>(null) }
    var startedAt by rememberSaveable { mutableLongStateOf(0L) }
    var runMs by rememberSaveable { mutableLongStateOf(0L) }
    var ask by remember { mutableStateOf(false) }

    // Degrees of real travel → the wire's tenths of a degree on the 0..180 scale.
    val stepX10 = (stepDeg * 1800f / SERVO_TRAVEL_DEG).roundToInt().coerceIn(1, 1800)
    val positions = 1800 / stepX10 + 1
    val holdMs = (holdS * 1000).roundToInt()
    val totalMs = positions * holdMs.toLong() + SWEEP_OVERHEAD_MS
    val running = busy == FIND_WIND
    val sweeping = tel.sail?.sweep == SweepState.NAV_SWEEP || tel.sail?.sweep == SweepState.BENCH_SWEEP

    fun run() {
        startedAt = System.currentTimeMillis()
        runMs = totalMs
        found = null
        findWind(stepX10, holdMs, totalMs + totalMs / 4 + 60_000) { r ->
            when {
                r.code.ok -> {
                    val b = Payloads.benchSweep(r.payload)
                    val w = b?.windDeg
                    if (w == null) say("The sweep ended without finding the wind.", false)
                    else {
                        // Pin it to the compass now, so it stays put if the turtle turns.
                        val h = heading ?: 0.0
                        found = FoundWind((h + w) % 360, (h + (b.altWindDeg ?: (w + 180))) % 360,
                            b.confidencePct, bowUp = heading == null)
                        say("Wind found: the sail luffed at ${Format.degrees(w)} " +
                            (b.confidencePct?.let { "($it% sure)." } ?: "."), true)
                    }
                }
                r.code == ResultCode.BAD_LENGTH -> say("This turtle's firmware can't take sweep settings. " +
                    "Update turtleOS to 2.6.5 or later.", false)
                r.code == ResultCode.NO_HARDWARE ->
                    say("Finding the wind needs the sail servo and its angle sensor (AS5600).", false)
                r.code == ResultCode.BUSY -> say("A sweep is already running.", false)
            }
        }
    }

    WCard {
        CardLabel("Wind-finder")
        WindDial(heading, phone?.deg, sail, found, Modifier.fillMaxWidth().aspectRatio(1f).padding(vertical = 4.dp))
        Legend(Wrangler.Ink, "Turtle heading", Format.heading(heading))
        Legend(Wrangler.PinkDark, "This phone", phone?.let {
            Format.degrees(it.deg) + if (it.trueNorth) " true" else " magnetic"
        })
        Legend(Wrangler.TextMuted, "Sail (encoder)", sail?.let { Format.degrees(it) })
        Legend(LocalWranglerPalette.current.accent, "Wind", found?.let { f ->
            "${Format.degrees(f.bearing)} (or ${Format.degrees(f.other)})" +
                (f.confidencePct?.let { " · $it% sure" } ?: "")
        })
        Muted(when {
            phone == null -> "This phone has no compass sensor, so it can't be lined up with the turtle."
            phone.trueNorth -> "Hold the phone flat and turn it until the pink marker meets the turtle's " +
                "needle: it then points where the turtle's bow does."
            else -> "Hold the phone flat and turn it until the pink marker meets the turtle's needle. " +
                "Without a turtle GPS fix the phone shows magnetic north, so they differ by the local declination."
        })
        if (found?.bowUp == true) Muted("No turtle heading: the wind is drawn with the bow at the top.")

        Spacer(Modifier.height(10.dp))
        SliderRow("Step between positions", "${stepDeg.roundToInt()}°")
        Slider(stepDeg, { stepDeg = it.roundToInt().toFloat() }, valueRange = 1f..20f, steps = 18,
            enabled = !running, colors = sliderColors())
        SliderRow("Hold at each position", "${holdS.roundToInt()} s")
        Slider(holdS, { holdS = it.roundToInt().toFloat() }, valueRange = 1f..10f, steps = 8,
            enabled = !running, colors = sliderColors())
        Muted("$positions positions over the servo's $SERVO_TRAVEL_DEG° · about ${Format.duration(totalMs)}")

        if (running && startedAt > 0) {
            val now by produceState(System.currentTimeMillis()) {
                while (true) { delay(1_000); value = System.currentTimeMillis() }
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { ((now - startedAt).toFloat() / runMs).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(), color = Wrangler.Fuchsia, trackColor = Wrangler.CardBorder,
            )
            Muted("Sweeping, about ${Format.duration((runMs - (now - startedAt)).coerceAtLeast(0))} left. " +
                "The sail and heading update while it holds each position; the turtle ignores its button " +
                "until it ends.")
        }
        Spacer(Modifier.height(8.dp))
        PinkButton("Find the Wind", { ask = true }, enabled = enabled && !sweeping &&
            tel.status?.servoPresent != false && tel.status?.as5600Present != false)

        Spacer(Modifier.height(8.dp))
        navWind?.let { Field("Autopilot sweep result", it) }
        TextButton(onClick = onNavSweep, enabled = enabled && !sweeping) {
            Text("Run the autopilot's own sweep", color = Wrangler.Primary, fontWeight = FontWeight.Bold)
        }
        Muted("The autopilot's luff sweep, with its own settings. It runs while the turtle is acquiring or sailing.")
    }

    if (ask) ConfirmDialog(
        title = "Find the wind?",
        body = "The sail servo steps through its whole travel, ${stepDeg.roundToInt()}° at a time, holding " +
            "each position ${holdS.roundToInt()} s: about ${Format.duration(totalMs)}. The turtle's autopilot " +
            "and button wait until it ends. Keep hands clear of the sail.",
        confirm = "Find the Wind",
        onConfirm = ::run,
        onDismiss = { ask = false },
    )
}

@Composable
private fun sliderColors() = SliderDefaults.colors(
    thumbColor = Wrangler.Primary, activeTrackColor = Wrangler.Primary,
    activeTickColor = Color.White.copy(alpha = 0.6f), inactiveTrackColor = Wrangler.CardBorder,
    inactiveTickColor = Wrangler.TextMuted.copy(alpha = 0.5f),
)

@Composable
private fun SliderRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Wrangler.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = Wrangler.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

/** A legend row: the colour it's drawn in, what it is, and its value. */
@Composable
private fun Legend(color: Color, label: String, value: String?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).padding(0.dp)) {
            Canvas(Modifier.size(10.dp)) { drawCircle(color) }
        }
        Spacer(Modifier.width(8.dp))
        Text(label, color = Wrangler.TextMuted, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(value ?: "—", color = Wrangler.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/**
 * North-up compass circle (the Dashboard dial's ring and ticks). The sail
 * bar is at heading + sail angle, assuming encoder 0° is the sail along the
 * hull, as on the Dashboard; the wind line uses the same frame.
 */
@Composable
private fun WindDial(heading: Double?, phone: Double?, sail: Double?, wind: FoundWind?, modifier: Modifier) {
    val pal = LocalWranglerPalette.current   // read here: a Canvas draws outside composition
    val labels = rememberTextMeasurer()
    Canvas(modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val ringW = 8.dp.toPx()
        val tickOuter = size.minDimension / 2f - 2.dp.toPx()
        val r = tickOuter - 12.dp.toPx() - 3.dp.toPx() - ringW / 2f
        fun at(deg: Double, len: Float): Offset {
            val a = Math.toRadians(deg - 90.0)
            return Offset(c.x + (len * cos(a)).toFloat(), c.y + (len * sin(a)).toFloat())
        }

        for (d in 0 until 360 step 5) {
            val (len, w, ink) = when {
                d % 30 == 0 -> Triple(12.dp, 2.dp, pal.ink)
                d % 10 == 0 -> Triple(8.dp, 1.5.dp, pal.ink)
                else -> Triple(4.dp, 1.dp, pal.textMuted)
            }
            drawLine(ink, at(d.toDouble(), tickOuter - len.toPx()), at(d.toDouble(), tickOuter), w.toPx())
        }
        drawCircle(pal.ink, r, c, style = Stroke(ringW))
        val inside = r - ringW / 2f - 13.dp.toPx()
        listOf(0 to "N", 90 to "E", 180 to "S", 270 to "W").forEach { (d, s) ->
            val m = labels.measure(s, TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold,
                color = if (d == 0) pal.ink else pal.textMuted))
            val p = at(d.toDouble(), inside)
            drawText(m, topLeft = Offset(p.x - m.size.width / 2f, p.y - m.size.height / 2f))
        }
        val reach = r - ringW / 2f - 26.dp.toPx()

        // Wind: the other end of the luff axis faint and dashed, the found end solid.
        wind?.let { w ->
            drawLine(pal.accent.copy(alpha = 0.45f), c, at(w.other, reach), 3.dp.toPx(),
                cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)))
            drawLine(pal.accent, c, at(w.bearing, r - ringW / 2f - 4.dp.toPx()), 6.dp.toPx(), cap = StrokeCap.Round)
        }

        // Sail: a grey bar through the centre.
        if (sail != null) {
            val h = heading ?: 0.0
            drawLine(pal.textMuted.copy(alpha = 0.75f), at(h + sail, reach * 0.62f),
                at(h + sail + 180.0, reach * 0.62f), 6.dp.toPx(), cap = StrokeCap.Round)
        }

        // Turtle heading: a dark needle and hub.
        heading?.let {
            drawLine(pal.surface, c, at(it, reach), 9.dp.toPx(), cap = StrokeCap.Round)
            drawLine(pal.ink, c, at(it, reach), 5.dp.toPx(), cap = StrokeCap.Round)
        }
        drawCircle(pal.ink, 7.dp.toPx(), c)
        drawCircle(pal.surface, 2.5.dp.toPx(), c)

        // This phone: a pink triangle riding the ring, point inward.
        phone?.let {
            val half = 10.dp.toPx()
            val a = Math.toRadians(it - 90.0)
            val side = Offset(-sin(a).toFloat(), cos(a).toFloat())
            val base = at(it, r + ringW / 2f + 2.dp.toPx())
            val tip = at(it, r - ringW / 2f - 10.dp.toPx())
            val tri = Path().apply {
                moveTo(tip.x, tip.y)
                lineTo(base.x + side.x * half, base.y + side.y * half)
                lineTo(base.x - side.x * half, base.y - side.y * half)
                close()
            }
            drawPath(tri, pal.pinkTint)
            drawPath(tri, pal.pinkDark, style = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round))
        }
    }
}
