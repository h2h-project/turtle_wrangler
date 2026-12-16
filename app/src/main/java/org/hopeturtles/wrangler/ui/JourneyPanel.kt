package org.hopeturtles.wrangler.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import org.hopeturtles.wrangler.ble.LatLon
import org.hopeturtles.wrangler.ble.TargetSource
import org.hopeturtles.wrangler.ble.Targets
import org.hopeturtles.wrangler.ble.TurtleTelemetry
import org.hopeturtles.wrangler.data.JourneyRecord
import org.hopeturtles.wrangler.data.StampEntry
import org.hopeturtles.wrangler.ui.theme.Brand
import org.hopeturtles.wrangler.ui.theme.Wrangler
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** "14:05", phone time zone. */
fun clockHm(unixS: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(unixS * 1000))

/** The target the turtle is steering for, from `0112` Targets' active source. */
fun activeTarget(t: Targets?): LatLon? = when (t?.activeSource) {
    TargetSource.SET_DESTINATION, TargetSource.SET_WAYPOINTS -> t.set
    TargetSource.MISSION_DESTINATION, TargetSource.MISSION_WAYPOINTS -> t.mission
    else -> null
}

/** The open journey's id, or null when none is open (or not known yet). */
fun openJourney(tel: TurtleTelemetry): Long? =
    tel.shore?.journeyId.takeIf { tel.status?.journeyActive == true }

/** Only the turtle: where it is, its heading, and whether the fix is old. */
fun turtleScene(tel: TurtleTelemetry): MapScene = MapScene(
    turtle = turtleAt(tel), headingDeg = tel.nav?.headingDeg,
    stale = Format.fixStale(tel.position), fixAgeS = tel.position?.fixAgeS,
)

/** The turtle's position when it has a fix; no marker at all without one. */
fun turtleAt(tel: TurtleTelemetry): LatLon? =
    tel.position?.takeIf { it.hasFix }?.let { LatLon(it.lat!!, it.lon!!) }

/**
 * The full live-map scene: the turtle and its heading, both targets, the
 * course line, this connection's trail and the GPS stamps. While a journey
 * is open, also its departure and planned leg, and only its own stamps.
 */
fun liveScene(
    tel: TurtleTelemetry, trail: List<LatLon>, journeys: List<JourneyRecord>, stamps: List<StampEntry>,
): MapScene {
    val turtle = turtleAt(tel)
    val active = activeTarget(tel.targets)
    val jid = openJourney(tel)
    val dep = jid?.let { id -> journeys.find { it.id == id }?.departure }
    return turtleScene(tel).copy(
        set = tel.targets?.set, mission = tel.targets?.mission, active = active,
        course = turtle != null && active != null,
        departure = dep, route = dep != null && active != null,
        trail = trail,
        stamps = if (jid != null) stamps.filter { it.journeyId == jid } else stamps,
    )
}

// ------------------------------------------------------------------ the panel

/**
 * Navigate's Journey panel (app plan Phase 7b), the screen's main panel: half
 * the screen high, in the top bar's green, hanging from the bar edge to edge
 * with rounded bottom corners. The journey map with its status pill
 * in the corner, and one button under it. With no journey open the map is
 * grey and shows only the turtle; once one is live it is in colour with the
 * departure, the destination, the leg between them, the trail and the course
 * line. Tap the map for the full map.
 */
@Composable
fun JourneyPanel(
    tel: TurtleTelemetry,
    enabled: Boolean,
    trail: List<LatLon>,
    journeys: List<JourneyRecord>,
    stamps: List<StampEntry>,
    onOpenMap: () -> Unit,
    onStart: () -> Unit,
    onEnd: () -> Unit,
) {
    val known = tel.status != null
    val live = openJourney(tel) != null
    val scene = if (live) liveScene(tel, trail, journeys, stamps)
        else turtleScene(tel)
    val win = LocalWindowInfo.current.containerSize
    val half = with(LocalDensity.current) { (win.height / 2).toDp() }
    TopPanel(Modifier.height(half)) {
        MapFrame(scene, grey = !live, onOpenMap, Modifier.weight(1f)) {
            when {
                !known -> Pill("Waiting…", Brand.Dark, Color.White.copy(alpha = 0.9f))
                live -> Pill("● Active journey", Color.White, Wrangler.Fuchsia)
                else -> Pill("No journey", Brand.Dark, Color.White.copy(alpha = 0.9f))
            }
        }
        Spacer(Modifier.height(12.dp))
        if (live) PinkButton("Stop journey", onEnd, enabled = enabled)
        else FuchsiaButton("Start journey", onStart, enabled = enabled && known)
    }
}

/**
 * A map in a rounded frame; tapping it opens the full map. The overlays say
 * when there's no fix or the fix is old, so a blank or faded map isn't a
 * mystery. [status] sits in the top-right corner.
 */
@Composable
fun MapFrame(
    scene: MapScene, grey: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier,
    status: (@Composable () -> Unit)? = null,
) {
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(1.dp, Wrangler.CardBorder,
        RoundedCornerShape(10.dp))) {
        TurtleMap(scene, Modifier.fillMaxSize(), grey = grey)
        // On top of the MapView, so the tap is ours, not the map's.
        Box(Modifier.fillMaxSize().clickable(onClick = onOpen))
        val note = when {
            scene.turtle == null -> "No GPS fix — the turtle's position is unknown"
            scene.stale -> "fix ${scene.fixAgeS ?: "?"} s old"
            else -> null
        }
        // Leave the top-right corner to the status pill.
        note?.let { Pill(it, Brand.Dark, Color.White.copy(alpha = 0.9f), Modifier.align(Alignment.TopStart)
            .padding(start = 8.dp, top = 8.dp, end = if (status != null) 130.dp else 8.dp)) }
        status?.let { Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) { it() } }
        Pill("Open map ›", Brand.Dark, Color.White.copy(alpha = 0.9f),
            Modifier.align(Alignment.BottomEnd).padding(8.dp))
    }
}

/**
 * Key to the journey map's marks: shape as well as colour. [past]: a logged
 * journey, where the target is its destination and the trail its route.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Legend(scene: MapScene, past: Boolean = false) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (scene.turtle != null) LegendDot("Turtle", TURTLE_C)
        if (scene.departure != null) LegendDot("Departure", DEPARTURE_C)
        if (scene.arrival != null) LegendDot("Arrival", ARRIVAL_C)
        if (scene.set != null) LegendDot(if (past) "Destination" else "Your target", SET_C)
        if (scene.mission != null) LegendDot("Mission", MISSION_C)
        if (scene.route) LegendLine("Planned leg", ROUTE_COLOR, dashed = true)
        if (scene.course) LegendLine("Course", COURSE_COLOR)
        if (scene.trail.isNotEmpty()) LegendLine(if (past) "Route" else "Trail", TRAIL_COLOR)
        if (scene.stamps.any { it.lat != null && !it.sent }) LegendDot("Stamped", STAMPED_C)
        if (scene.stamps.any { it.lat != null && it.sent }) LegendDot("Sent", SENT_C)
    }
}

@Composable
fun LegendDot(label: String, c: Mark) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).background(if (c.fill == Color.White) Wrangler.Surface else c.fill, CircleShape)
            .border(if (c.fill == Color.White) 3.dp else 0.dp, c.stroke, CircleShape))
        Text(" $label", color = Wrangler.Text, fontSize = 12.sp)
    }
}

@Composable
private fun LegendLine(label: String, color: Color, dashed: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.width(18.dp).height(10.dp)) {
            drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 3.dp.toPx(),
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(5f, 4f)) else null)
        }
        Text(" $label", color = Wrangler.Text, fontSize = 12.sp)
    }
}

fun elapsed(s: Long): String = when {
    s < 0 -> "—"
    s < 3_600 -> "${s / 60} min"
    s < 86_400 -> "${s / 3_600} h ${(s % 3_600) / 60} min"
    else -> "${s / 86_400} d ${(s % 86_400) / 3_600} h"
}

// ------------------------------------------------------------------ setup

/** Where the start modal is once Embark! has been tapped. */
sealed interface Embark {
    data object Sending : Embark
    data object Started : Embark
    data class Failed(val why: String) : Embark
}

/**
 * "Start journey" modal. With a destination set: "Ready to go?" and Embark!,
 * which sends JOURNEY_START; the turtle stamps its own fix as the departure
 * (it takes no coordinates, and refuses without a fix). Without one, first
 * choose: pick on the map (the caller opens the picker; the modal is still
 * open on return), the mission target (sent here, then on to "Ready to go?"),
 * or cancel. [embark] is the outcome once Embark! is tapped.
 */
@Composable
fun JourneySetupDialog(
    tel: TurtleTelemetry,
    enabled: Boolean,
    embark: Embark?,
    onPickOnMap: () -> Unit,
    onUseMission: () -> Unit,
    onEmbark: () -> Unit,
    onDismiss: () -> Unit,
) {
    val destOk = activeTarget(tel.targets) != null
    Dialog(onDismissRequest = { if (embark != Embark.Sending) onDismiss() }) {
        Column(
            Modifier.fillMaxWidth().background(Wrangler.Surface, RoundedCornerShape(16.dp))
                .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when {
                embark == Embark.Started -> {
                    Text("🐢", fontSize = 72.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                    Text("All aboard!", fontWeight = FontWeight.Bold, color = Wrangler.Ink, fontSize = 30.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally))
                    Text("Your journey has begun.", color = Wrangler.Text, fontSize = 16.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally))
                    Spacer(Modifier.height(4.dp))
                    GreenOutlineButton("Done", onDismiss)
                }
                embark is Embark.Failed -> {
                    Text("The journey couldn't start", fontWeight = FontWeight.Bold, color = Wrangler.Ink,
                        fontSize = 20.sp)
                    Text(embark.why, color = Wrangler.PinkDark, fontSize = 15.sp)
                    Spacer(Modifier.height(4.dp))
                    GreenOutlineButton("Close", onDismiss)
                }
                destOk -> {
                    Text("Ready to go?", fontWeight = FontWeight.Bold, color = Wrangler.Ink, fontSize = 20.sp)
                    Text("We'll set the turtle's departure point to its current location and start the journey.",
                        color = Wrangler.Text, fontSize = 15.sp)
                    Muted("Its own GPS position, not this phone's.")
                    if (tel.status?.rtcSynced == false) {
                        Text("The turtle's clock isn't set, so it can't date a journey. Set it from the GPS tab first.",
                            color = Wrangler.PinkDark, fontSize = 13.sp)
                    }
                    if (tel.sail?.calibrating == true) {
                        Text("A sail calibration is running. Starting the journey ends it and hands the sail to the autopilot.",
                            color = Wrangler.PinkDark, fontSize = 13.sp)
                    } else if (tel.sail?.calAt == 0L && tel.status?.servoPresent != false) {
                        Text("The sail has never been calibrated, so the autopilot can't know where it points. " +
                            "Calibrate it in Diagnostics first.", color = Wrangler.PinkDark, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(4.dp))
                    FuchsiaButton(if (embark == Embark.Sending) "Embarking…" else "Embark!", onEmbark,
                        enabled = enabled && embark == null)
                    TextButton(onClick = onDismiss, enabled = embark == null,
                        modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("Cancel", color = Wrangler.TextMuted)
                    }
                }
                else -> {
                    Text("Where to?", fontWeight = FontWeight.Bold, color = Wrangler.Ink, fontSize = 20.sp)
                    Text("The turtle has no destination yet. Choose one:", color = Wrangler.Text, fontSize = 15.sp)
                    Spacer(Modifier.height(4.dp))
                    GreenOutlineButton("Pick on map", onPickOnMap, enabled = enabled)
                    GreenOutlineButton("Use mission target", onUseMission,
                        enabled = enabled && tel.targets?.mission != null)
                    if (tel.targets?.mission == null) Muted("No mission target is stored on the turtle.")
                    TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("Cancel", color = Wrangler.TextMuted)
                    }
                }
            }
        }
    }
}
