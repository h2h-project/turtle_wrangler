package org.hopeturtles.wrangler.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.hopeturtles.wrangler.ble.Sail
import org.hopeturtles.wrangler.ble.SweepState
import org.hopeturtles.wrangler.ui.theme.LocalWranglerPalette
import org.hopeturtles.wrangler.ui.theme.Wrangler
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** After a touch, show the finger's angle this long before trusting telemetry again. */
private const val LOCAL_MS = 3_000L

/** A touch this close to the knob (command degrees) grabs it rather than sending a move. */
private const val GRAB_DEG = 6

/**
 * The fitted servo's real travel, end stop to end stop: the MG996R-type
 * servo on the current turtles turns about 270° over servo_min_us..max_us.
 * SERVO_SET_ANGLE's 0..180 always spans that full travel (contract), so the
 * dial draws and labels it as 0..[SERVO_TRAVEL_DEG] and converts.
 */
const val SERVO_TRAVEL_DEG = 270

/** Where the arc starts, in Canvas degrees (0 = right, clockwise): bottom left. */
private const val ARC_START = 135f

/**
 * Servo dial, the green panel at the top of Diagnostics: the dial on its
 * own light frame, edge to edge like the Dashboard's heading panel. Slide a
 * finger along the 270° arc to move the sail
 * servo from one end stop (0°, bottom left) over the top to the other
 * ([SERVO_TRAVEL_DEG]°, bottom right) — SERVO_SET_ANGLE, streamed latest-wins by
 * the ViewModel. Values here are the command's 0..180 scale; only the
 * drawing and the labels are in real degrees. Only touches on the arc band
 * are taken, so the page still scrolls elsewhere. [facingDeg]: the true
 * bearing the sail faces, or null when the turtle can't know it; [footer]
 * goes at the foot of the green panel.
 */
@Composable
fun ServoDial(
    sail: Sail?, servoPresent: Boolean?, enabled: Boolean, onSet: (Int) -> Unit,
    facingDeg: Double? = null, footer: @Composable () -> Unit = {},
) {
    val haptics = LocalHapticFeedback.current
    var local by remember { mutableStateOf<Int?>(null) }
    var localAt by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    val sweeping = sail?.sweep == SweepState.NAV_SWEEP || sail?.sweep == SweepState.BENCH_SWEEP
    val usable = enabled && servoPresent != false && !sweeping && sail?.calibrating != true
    val canTouch by rememberUpdatedState(usable)
    val send by rememberUpdatedState(onSet)

    val recent = dragging || System.currentTimeMillis() - localAt < LOCAL_MS
    val shown: Double? = if (recent && local != null) local!!.toDouble() else sail?.servoPosDeg ?: local?.toDouble()
    val shownNow by rememberUpdatedState(shown)

    TopPanel {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Wrangler.Surface)
            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)) {
        Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
            val pal = LocalWranglerPalette.current   // read here: a Canvas draws outside composition
            Canvas(
                Modifier.fillMaxWidth().aspectRatio(1.25f).pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val g = geometry(size.width.toFloat(), size.height.toFloat(), density)
                        if (!canTouch || !g.onBand(down.position)) return@awaitEachGesture
                        down.consume()
                        dragging = true
                        fun take(p: Offset) {
                            val d = g.angleAt(p)
                            if (d != local) {
                                if (local != null && d / 10 != local!! / 10) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                local = d
                                send(d)
                            }
                            localAt = System.currentTimeMillis()
                        }
                        // Landing on the knob grabs it without moving the servo;
                        // a touch elsewhere on the arc sends the servo there.
                        val at = g.angleAt(down.position)
                        val knob = shownNow?.roundToInt()
                        if (knob != null && abs(at - knob) <= GRAB_DEG) {
                            local = knob
                            localAt = System.currentTimeMillis()
                        } else take(down.position)
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) break
                            c.consume()
                            take(c.position)
                        }
                        localAt = System.currentTimeMillis()
                        dragging = false
                    }
                },
            ) {
                val g = geometry(size.width, size.height, density)
                val stroke = g.band
                val arcTopLeft = Offset(g.cx - g.r, g.cy - g.r)
                val arcSize = Size(g.r * 2, g.r * 2)
                // Track, then the filled part from the 0° end to the position.
                drawArc(pal.cardBorder, ARC_START, SERVO_TRAVEL_DEG.toFloat(), false, arcTopLeft, arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round))
                val v = shown?.toFloat()?.coerceIn(0f, 180f)?.let { it * SERVO_TRAVEL_DEG / 180f }   // real degrees
                val ink = if (usable) pal.primary else pal.textMuted
                if (v != null && v > 0f) {
                    drawArc(ink.copy(alpha = 0.35f), ARC_START, v, false, arcTopLeft, arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Round))
                }
                // Ticks every 45° of real travel, just inside the track.
                for (t in 0..SERVO_TRAVEL_DEG step 45) {
                    val a = Math.toRadians(ARC_START + t.toDouble())
                    val r1 = g.r - stroke / 2 - 4.dp.toPx()
                    val r2 = r1 - 6.dp.toPx()
                    drawLine(pal.textMuted,
                        Offset(g.cx + r1 * cos(a).toFloat(), g.cy + r1 * sin(a).toFloat()),
                        Offset(g.cx + r2 * cos(a).toFloat(), g.cy + r2 * sin(a).toFloat()), 1.5.dp.toPx())
                }
                // Knob.
                if (v != null) {
                    val a = Math.toRadians(ARC_START + v.toDouble())
                    val k = Offset(g.cx + g.r * cos(a).toFloat(), g.cy + g.r * sin(a).toFloat())
                    drawCircle(ink, stroke * 0.95f, k)
                    drawCircle(pal.surface, stroke * 0.95f, k, style = Stroke(2.5.dp.toPx()))
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = 2.dp)) {
                Text(shown?.let { "${(it * SERVO_TRAVEL_DEG / 180).roundToInt()}°" } ?: "—", fontSize = 34.sp,
                    fontWeight = FontWeight.Bold, color = Wrangler.Ink)
                Text("Sail servo", color = Wrangler.Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                facingDeg?.let { Muted("Facing ${Format.heading(it)}") }
            }
        }
        androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth()) {
            Muted("0°")
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            Muted("$SERVO_TRAVEL_DEG°")
        }
        }
        val onGreen = Color.White.copy(alpha = 0.85f)
        Text(when {
            servoPresent == false -> "This turtle has no servo fitted (servo_present is off)."
            sweeping -> "A luff sweep is moving the servo — wait for it to finish."
            sail?.calibrating == true -> "The sail calibration below is holding the servo."
            !enabled -> "Commands are unavailable on this link."
            (sail?.manualHoldS ?: 0) > 0 -> "Hand control — the autopilot takes the sail back in ${sail!!.manualHoldS} s."
            sail?.servoPosDeg != null -> "The autopilot has the sail. Slide along the arc to take it by hand for 60 s."
            else -> "Slide along the arc to move the servo from one end stop to the other."
        }, color = onGreen, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        sail?.sailDeg?.let {
            Text("Sail angle (encoder): ${Format.degrees(it)}", color = Color.White,
                fontWeight = FontWeight.Medium, fontSize = 14.sp)
        }
        footer()
    }
}

/** Arc geometry shared by drawing and touch: a [SERVO_TRAVEL_DEG] arc open at the bottom. */
private class DialGeometry(val cx: Float, val cy: Float, val r: Float, val band: Float, val slop: Float) {
    /** Real degrees along the arc from its 0° end (above [SERVO_TRAVEL_DEG]: the gap at the bottom). */
    private fun along(p: Offset): Double {
        val a = Math.toDegrees(atan2((p.y - cy).toDouble(), (p.x - cx).toDouble()))
        return ((a - ARC_START) % 360 + 360) % 360
    }

    /** Touches within the band (plus finger slop), on the arc or just past its ends. */
    fun onBand(p: Offset): Boolean {
        val d = hypot(p.x - cx, p.y - cy)
        val t = along(p)
        return d in (r - band / 2 - slop)..(r + band / 2 + slop) && (t <= SERVO_TRAVEL_DEG + 20 || t >= 340)
    }

    /** Command degrees, 0..180 over the arc; the gap at the bottom clamps to the nearer end. */
    fun angleAt(p: Offset): Int {
        val t = along(p)
        val real = when {
            t <= SERVO_TRAVEL_DEG -> t
            t < (SERVO_TRAVEL_DEG + 360) / 2.0 -> SERVO_TRAVEL_DEG.toDouble()
            else -> 0.0
        }
        return (real * 180 / SERVO_TRAVEL_DEG).roundToInt().coerceIn(0, 180)
    }
}

private fun geometry(w: Float, h: Float, density: Float): DialGeometry {
    val band = 14f * density
    val pad = band + 6f * density          // room for the knob all round
    // The arc reaches r above the centre and r·sin45° below it.
    val dip = sin(Math.toRadians(ARC_START - 90.0)).toFloat()
    val r = minOf(w / 2 - pad, (h - 2 * pad) / (1 + dip))
    return DialGeometry(w / 2, pad + r, r, band, 22f * density)
}
