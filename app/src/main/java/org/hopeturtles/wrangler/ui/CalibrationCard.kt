package org.hopeturtles.wrangler.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.hopeturtles.wrangler.ble.CalState
import org.hopeturtles.wrangler.ble.CommandResult
import org.hopeturtles.wrangler.ble.Op
import org.hopeturtles.wrangler.ble.Payloads
import org.hopeturtles.wrangler.ble.ResultCode
import org.hopeturtles.wrangler.ble.SweepState
import org.hopeturtles.wrangler.ble.SwingCheck
import org.hopeturtles.wrangler.ble.SwingProblem
import org.hopeturtles.wrangler.ble.TurtleTelemetry
import org.hopeturtles.wrangler.ui.theme.Wrangler
import java.text.DateFormat
import java.util.Date

/** Two arrivals at the servo's centre further apart than this: something is loose. */
private const val REPEAT_OK_DEG = 2.0

/** "The bow points at true north now" waiting for a yes: offset now → after, at this heading. */
private data class NorthAsk(val from: Int, val to: Int, val headingDeg: Double)

private enum class Step(val title: String) {
    NORTH("Point the bow north"), CENTRE("Centre the servo"),
    ALIGN("Align the sail to the bow"), CHECK("Check swing")
}

/**
 * Diagnostics' guided calibration: the bow to true north (the compass
 * offset), then the sail. The sail clamps onto a shaft the servo turns, so
 * the turtle centres the servo and holds it there while the user turns the
 * sail to the bow and tightens it; then the zero is saved and a short swing
 * checks it. From the centring on, the step shown is the turtle's own
 * `cal_state`, so leaving this tab or losing the link doesn't lose the place.
 */
@Composable
fun CalibrationCard(tel: TurtleTelemetry, enabled: Boolean, run: RunCommand, say: (String, Boolean) -> Unit) {
    val sail = tel.sail
    val cal = sail?.calState ?: CalState.IDLE
    var open by rememberSaveable { mutableStateOf(false) }
    var northDone by rememberSaveable { mutableStateOf(false) }
    var realign by rememberSaveable { mutableStateOf(false) }      // the sail slipped in the check swing
    var apart by remember { mutableStateOf<Double?>(null) }
    var swing by remember { mutableStateOf<SwingCheck?>(null) }
    var askNorth by remember { mutableStateOf<NorthAsk?>(null) }
    var askMove by remember { mutableStateOf<Step?>(null) }

    val step = when (cal) {
        CalState.IDLE, CalState.UNKNOWN -> if (!open) null else if (northDone) Step.CENTRE else Step.NORTH
        CalState.CENTRING -> Step.CENTRE
        CalState.CENTRED -> Step.ALIGN
        CalState.ZEROED, CalState.SWINGING, CalState.CHECKED -> if (realign) Step.ALIGN else Step.CHECK
    }

    fun send(label: String, action: Int, onOk: (CommandResult) -> Unit) =
        run(label, Op.SAIL_CALIBRATE, byteArrayOf(action.toByte())) { r ->
            if (r.code.ok) onOk(r) else calError(r)?.let { say(it, false) }
        }

    fun centre() = send("Centring the servo", Payloads.CAL_CENTRE) { r ->
        apart = Payloads.calRepeat(r.payload)
        realign = false
        val a = apart
        when {
            a == null -> say("The sail sensor didn't settle, so the servo was let go. Shelter the sail from the wind and try again.", false)
            a > REPEAT_OK_DEG -> say("Centred, but the two tries ended %.1f° apart.".format(a), false)
            else -> say("The servo is centred and holding.", true)
        }
    }

    fun zero() = send("Saving the sail's zero", Payloads.CAL_ZERO) { r ->
        val off = Payloads.calOffset(r.payload)
        if (off == null) say("The sail sensor didn't settle, so nothing was saved. Hold the sail still and try again.", false)
        else { realign = false; swing = null; say("Saved: the sail reads 0° facing the bow (offset $off°).", true) }
    }

    fun check() = send("Check swing", Payloads.CAL_SWING) { r ->
        swing = Payloads.calSwing(r.payload)
        val ok = swing?.problem == null && swing != null
        say(if (ok) "Check swing done: the sensor followed the servo." else "The check swing found a problem.", ok)
    }

    fun finish(done: Boolean) {
        val close = { open = false; northDone = false; realign = false; apart = null; swing = null }
        if (cal == CalState.IDLE) close()
        else send(if (done) "Finish calibration" else "Stop calibration", Payloads.CAL_END) {
            close()
            say(if (done) "Calibrated. The autopilot has the sail again."
                else "Calibration stopped. The autopilot has the sail again.", true)
        }
    }

    WCard {
        CardLabel("Calibrate bow and sail")
        if (step == null) {
            Summary(tel)
            Spacer(Modifier.height(8.dp))
            PinkButton("Start calibration", { open = true }, enabled = enabled)
            return@WCard
        }
        Spacer(Modifier.height(4.dp))
        Step.entries.forEach { StepRow(it, step) }
        Spacer(Modifier.height(10.dp))

        when (step) {
            Step.NORTH -> {
                val nav = tel.nav
                val offset = nav?.compassOffsetDeg
                Body("Turn the turtle until its bow points at true north (not magnetic north).")
                Field("Heading", nav?.headingDeg?.let { "%.0f°".format(it) })
                Field("Compass offset", offset?.let { "$it°" })
                if (tel.status?.magPresent == false) Muted("No compass found on this turtle.")
                else if (nav != null && offset == null) {
                    Muted("This turtle's firmware doesn't report its compass offset. Update turtleOS to set it here.")
                }
                Spacer(Modifier.height(8.dp))
                FuchsiaButton("The bow points at true north now", {
                    val h = nav?.headingDeg
                    if (offset != null && h != null) askNorth = NorthAsk(offset, Payloads.northOffset(offset, h), h)
                }, enabled = enabled && offset != null && nav.headingDeg != null)
                GreenOutlineButton("North is already set", { northDone = true })
            }
            Step.CENTRE -> when {
                sail != null && sail.calState == null ->
                    Muted("This turtle's firmware can't calibrate its sail. Update turtleOS to 2.7.3 or later.")
                cal == CalState.CENTRING -> Working("Centring the servo. Keep clear of the sail.")
                else -> {
                    Body("The turtle moves its servo to the middle of its travel, checks it arrives at the same " +
                        "place twice, and holds it there while you work on the sail.")
                    if (tel.journey?.openId != null) Muted("A journey is open. Stop it before calibrating the sail.")
                    if (tel.status?.servoPresent == false) Muted("This turtle has no servo fitted (servo_present is off).")
                    if (tel.status?.as5600Present == false) Muted("No sail angle sensor found on this turtle.")
                    Spacer(Modifier.height(8.dp))
                    FuchsiaButton("Centre the servo", { askMove = Step.CENTRE },
                        enabled = enabled && sail != null && tel.journey?.openId == null &&
                            sail.sweep != SweepState.NAV_SWEEP && sail.sweep != SweepState.BENCH_SWEEP &&
                            tel.status?.servoPresent != false && tel.status?.as5600Present != false)
                }
            }
            Step.ALIGN -> {
                apart?.let { a ->
                    if (a > REPEAT_OK_DEG) Warn("The servo's two tries ended %.1f° apart. Check for a loose belt, "
                        .format(a) + "pulley or servo horn, then centre it again.")
                    else Muted("Centred: two tries ended %.1f° apart.".format(a))
                }
                Body("1. Loosen the sail on its shaft.\n2. Turn it until it faces the bow.\n" +
                    "3. Tighten and lock it down.\n4. Mark a line across the sail and the shaft, so a slip shows.")
                Field("Sail angle", Format.degrees(sail?.sailDeg))
                Holding(sail?.calHoldS)
                Spacer(Modifier.height(8.dp))
                FuchsiaButton("It's tight and faces the bow", ::zero, enabled = enabled)
                GreenOutlineButton("Centre the servo again", { askMove = Step.CENTRE }, enabled = enabled)
            }
            Step.CHECK -> when (cal) {
                CalState.SWINGING -> Working("Swinging the sail 30° each way. Keep clear and watch it.")
                CalState.CHECKED -> {
                    val s = swing
                    if (s != null) SwingResult(s) else Body("The check swing is done.")
                    Body("Does the sail still face the bow, with your mark lined up?")
                    Holding(sail?.calHoldS)
                    Spacer(Modifier.height(8.dp))
                    val clean = s?.problem == null
                    if (clean) FuchsiaButton("Yes, finish", { finish(true) }, enabled = enabled)
                    else FuchsiaButton("Swing again", { askMove = Step.CHECK }, enabled = enabled)
                    GreenOutlineButton("No, align it again", { realign = true }, enabled = enabled)
                    if (clean) TextLink("Swing again", enabled) { askMove = Step.CHECK }
                    else TextLink("Finish anyway", enabled) { finish(true) }
                }
                else -> {
                    Body("The sail's zero is saved. Now the servo swings the sail 30° each way and back, " +
                        "to check that the sensor follows and nothing slips.")
                    swing?.let { SwingResult(it) }
                    Holding(sail?.calHoldS)
                    Spacer(Modifier.height(8.dp))
                    FuchsiaButton("Swing the sail", { askMove = Step.CHECK }, enabled = enabled)
                    GreenOutlineButton("Align the sail again", { realign = true }, enabled = enabled)
                }
            }
        }
        if (cal != CalState.CENTRING && cal != CalState.SWINGING) {
            TextLink(if (cal == CalState.IDLE) "Cancel" else "Stop and release the servo",
                enabled || cal == CalState.IDLE) { finish(false) }
        }
    }

    askNorth?.let { n ->
        ConfirmDialog(
            title = "Set north here?",
            body = "The turtle's bow must point at true north now (not magnetic north). Its heading " +
                "reads %.0f°; the compass offset changes from ${n.from}° to ${n.to}° so it reads 0°. "
                    .format(n.headingDeg) + "The autopilot steers by this heading.",
            confirm = "Set north",
            onConfirm = {
                run("Compass: north here", Op.COMPASS_SET_OFFSET, Payloads.compassOffset(n.to)) { r ->
                    if (r.code.ok) { northDone = true; say("Compass offset is now ${n.to}°.", true) }
                }
            },
            onDismiss = { askNorth = null },
        )
    }
    askMove?.let { s ->
        ConfirmDialog(
            title = if (s == Step.CENTRE) "Centre the servo?" else "Swing the sail?",
            body = (if (s == Step.CENTRE) "The sail turns, perhaps quickly and a long way, then holds still. "
                else "The sail turns 30° one way, 30° the other, then back. ") +
                "Keep hands, tools and lines clear until it stops.",
            confirm = if (s == Step.CENTRE) "Centre it" else "Swing it",
            onConfirm = { if (s == Step.CENTRE) centre() else check() },
            onDismiss = { askMove = null },
        )
    }
}

/** What to say when a calibration step is refused; null = the generic message says it. */
private fun calError(r: CommandResult): String? = when (r.code) {
    ResultCode.WRONG_STATE -> when (r.payload.firstOrNull()?.toInt()) {
        0 -> "A journey is open. Stop it before calibrating the sail."
        1 -> "The turtle has let go of the servo. Centre it again."
        2 -> "Save the sail's zero first."
        else -> null
    }
    ResultCode.NO_HARDWARE -> "Calibrating needs the sail servo with its power on, and the sail angle sensor " +
        "(AS5600) with its magnet in place."
    ResultCode.BUSY -> "The turtle is busy, or a sweep is moving the sail. Try again in a moment."
    ResultCode.UNKNOWN_OPCODE -> "This turtle's firmware can't calibrate its sail. Update turtleOS to 2.7.3 or later."
    else -> null
}

/** When the sail was calibrated, for the card and the journey warning; null = the firmware can't say. */
fun sailCalibrated(calAt: Long?): String? = when (calAt) {
    null -> null
    0L -> "Never"
    1L -> "Yes (turtle's clock wasn't set)"
    else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(calAt * 1000))
}

@Composable
private fun Summary(tel: TurtleTelemetry) {
    Field("Heading", tel.nav?.headingDeg?.let { "%.0f°".format(it) })
    Field("Compass offset", tel.nav?.compassOffsetDeg?.let { "$it°" })
    Field("Sail angle", Format.degrees(tel.sail?.sailDeg))
    Field("Sail offset", tel.sail?.offsetDeg?.let { "$it°" })
    Field("Sail calibrated", sailCalibrated(tel.sail?.calAt))
    if (tel.sail?.calAt == 0L) Warn("The sail has never been calibrated, so the turtle doesn't know where it points.")
    else Muted("Do this again whenever the sail has been moved on its shaft.")
}

@Composable
private fun StepRow(s: Step, now: Step) {
    val done = s < now
    val color = if (s == now) Wrangler.Ink else if (done) Wrangler.Primary else Wrangler.TextMuted
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(if (done) "✓" else "${s.ordinal + 1}", color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.width(20.dp))
        Text(s.title, color = color, fontSize = 14.sp,
            fontWeight = if (s == now) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun SwingResult(s: SwingCheck) {
    Field("Swung", if (s.plusDeg == null || s.minusDeg == null) null
        else "%+.0f° and %+.0f°".format(s.plusDeg, s.minusDeg))
    Field("Back at centre", s.backDeg?.let { "%.1f°".format(it) })
    when (s.problem) {
        SwingProblem.NOT_SETTLED -> Warn("The sail sensor didn't settle. Shelter the sail from the wind and swing again.")
        SwingProblem.NOT_FOLLOWING -> Warn("The sail sensor didn't follow the servo. Check the belt, the pulleys and the sensor's magnet.")
        SwingProblem.WRONG_DISTANCE -> Warn("The shaft didn't turn 30° each way. Check for a slipping belt or pulley.")
        SwingProblem.NOT_BACK -> Warn("The shaft didn't come back to 0°. Check for a slipping belt, pulley or servo horn.")
        null -> Muted("Seen from above, the sensor says the sail turned " +
            (if (s.plusDeg!! > 0) "clockwise first, then anticlockwise" else "anticlockwise first, then clockwise") +
            ". If you saw the opposite, the sensor reads backwards and wind angles will be mirrored.")
    }
}

@Composable
private fun Working(text: String) {
    Body(text)
    LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp), color = Wrangler.Fuchsia,
        trackColor = Wrangler.CardBorder)
}

@Composable
private fun Holding(holdS: Int?) {
    if (holdS != null && holdS > 0) Muted("The turtle holds the servo for another ${Format.duration(holdS * 1000L)}.")
}

@Composable
private fun Body(text: String) {
    Text(text, color = Wrangler.Text, fontSize = 14.sp, modifier = Modifier.padding(bottom = 6.dp))
}

@Composable
private fun Warn(text: String) {
    Text(text, color = Wrangler.PinkDark, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun TextLink(text: String, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text(text, color = Wrangler.TextMuted)
    }
}
