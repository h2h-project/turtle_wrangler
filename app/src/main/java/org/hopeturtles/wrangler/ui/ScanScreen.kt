package org.hopeturtles.wrangler.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.hopeturtles.wrangler.R
import org.hopeturtles.wrangler.ble.FoundTurtle
import org.hopeturtles.wrangler.data.LastSeen
import org.hopeturtles.wrangler.ui.theme.Brand
import org.hopeturtles.wrangler.ui.theme.Wrangler

/**
 * The green home screen when no turtle is connected: turtles found so far
 * at the top, the ASCII turtle in the middle (it swims while scanning, in
 * place of a spinner), and Scan / Connect to Server at the bottom. Tap
 * Scan again while it's scanning to stop; Connect to Server opens the
 * hopeturtles.org login or My turtles (shore data, app plan Phase 8). No top bar, and the splash's
 * contour background, so it reads as a continuation of the splash.
 * Top right: sun/moon flips light/dark; ? and ⓘ turn the screen over like a
 * card (in opposite directions) to the pairing help and the About page.
 * × or Back turns it back.
 */
@Composable
fun ScanScreen(
    found: List<FoundTurtle>,
    scanning: Boolean,
    noTurtles: Boolean,
    lastSeen: List<LastSeen>,
    onScan: () -> Unit,
    onCancel: () -> Unit,
    onPick: (FoundTurtle) -> Unit,
    onServer: () -> Unit,
) {
    // The card's back: help or about, or none. It stays set while the card
    // turns back over, and clears once the scan screen faces up again.
    var back by rememberSaveable { mutableStateOf(Back.NONE) }
    val turn = remember { Animatable(if (back == Back.NONE) 0f else 180f) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    fun flipTo(page: Back) {
        val open = page != Back.NONE
        if (open) back = page
        scope.launch {
            if (animationsOff(ctx)) turn.snapTo(if (open) 180f else 0f)
            else turn.animateTo(if (open) 180f else 0f, tween(FLIP_MS, easing = FastOutSlowInEasing))
            if (!open) back = Back.NONE
        }
    }
    val close = { flipTo(Back.NONE) }

    // Behind the card while it's edge-on: plain dark green.
    Box(Modifier.fillMaxSize().background(Brand.Dark)) {
        // Help turns one way, About the other. The angle is read only while
        // drawing; composition changes just once, as the card goes edge-on.
        val sign = if (back == Back.ABOUT) -1f else 1f
        val backUp by remember { derivedStateOf { turn.value >= 90f } }
        if (!backUp) Box(Modifier.fillMaxSize().graphicsLayer {
            rotationY = sign * turn.value
            cameraDistance = CAMERA_DISTANCE * density
        }) {
            Column(
                Modifier.fillMaxSize()
                    .paint(painterResource(R.drawable.splash_background), contentScale = ContentScale.Crop)
                    .safeDrawingPadding().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Equal weights above and below keep the turtle in the middle; the
                // status line sits at the top of the lower half so it can't push it.
                // Top padding clears the ? and ⓘ icons without moving the turtle.
                Box(Modifier.weight(1f).fillMaxWidth().padding(top = 40.dp)) {
                    if (found.isNotEmpty()) {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(found, key = { it.address }) { t -> TurtleRow(t, onPick) }
                        }
                    } else if (noTurtles && lastSeen.isNotEmpty()) {
                        LastSeenCards(lastSeen)
                    }
                }

                SwimmingTurtle(scanning)

                Column(
                    Modifier.weight(1f).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val status = when {
                        scanning -> null   // the swimming turtle and the button say it
                        found.isNotEmpty() -> "Tap a turtle to connect."
                        noTurtles -> "Sorry, we can't find any turtles nearby. Is the turtle's Bluetooth " +
                            "window open? Visit its Bluetooth screen to reopen it."
                        else -> "Tap Scan to look for turtles."
                    }
                    if (status != null) Text(
                        status,
                        color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 12.dp, start = 16.dp, end = 16.dp),
                    )
                    Spacer(Modifier.weight(1f))
                    // Pink letters on white, no pink fill.
                    // While scanning it reads "Scanning…" with a spinner, and tapping it cancels.
                    Button(
                        onClick = if (scanning) onCancel else onScan,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White),
                    ) {
                        if (scanning) Box(Modifier.fillMaxWidth()) {
                            AsciiSpinner(Modifier.align(Alignment.CenterStart))
                            ScanningLabel(Modifier.align(Alignment.Center))
                        } else Text("Scan for Turtles", color = Brand.PinkDark, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onServer,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        border = BorderStroke(1.dp, Color.White),
                    ) {
                        Text("Connect to Server", color = Color.White, fontWeight = FontWeight.Normal, fontSize = 18.sp)
                    }
                }
            }
            Row(Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(end = 4.dp)) {
                ThemeToggleButton()
                CircleGlyphButton("?", "How to pair a turtle", onClick = { flipTo(Back.HELP) })
                CircleGlyphButton("i", "About Wrangler", onClick = { flipTo(Back.ABOUT) })
            }
        } else Box(Modifier.fillMaxSize().graphicsLayer {
            // Pre-turned half a turn, so the back reads the right way round.
            rotationY = sign * (turn.value - 180f)
            cameraDistance = CAMERA_DISTANCE * density
        }) {
            when (back) {
                Back.HELP -> PairingHelp(onClose = close)
                Back.ABOUT -> AboutScreen(onClose = close)
                Back.NONE -> {}
            }
        }
    }
}

/** What's on the back of the scan screen when it's turned over. */
private enum class Back { NONE, HELP, ABOUT }

/** One way, in ms: about the time it takes to turn over a real card. */
private const val FLIP_MS = 450

/** In dp (× density): far enough back that a full-screen card doesn't distort mid-turn. */
private const val CAMERA_DISTANCE = 40f

/** The phone's "Remove animations" setting: switch screens without the turn. */
private fun animationsOff(ctx: Context) =
    Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/** Swims (logo-2 / logo-3, 0.5 s each) while scanning; smiles otherwise. */
@Composable
private fun SwimmingTurtle(scanning: Boolean) {
    var frame by remember { mutableStateOf(TurtleAscii.SMILE) }
    LaunchedEffect(scanning) {
        if (!scanning) {
            frame = TurtleAscii.SMILE
            return@LaunchedEffect
        }
        while (true) {
            frame = TurtleAscii.SWIM_2
            delay(500)
            frame = TurtleAscii.SWIM_3
            delay(500)
        }
    }
    AsciiTurtle(frame, fontSize = 8.sp)
}

private const val MAX_DOTS = 5

/**
 * "Scanning" with dots that count . .. ... .... ..... (none), 0.5 s each.
 * The dots that aren't showing are drawn transparent so the word never shifts.
 */
@Composable
private fun ScanningLabel(modifier: Modifier = Modifier) {
    var dots by remember { mutableIntStateOf(1) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            dots = (dots + 1) % (MAX_DOTS + 1)
        }
    }
    Text(
        buildAnnotatedString {
            append("Scanning")
            append(".".repeat(dots))
            withStyle(SpanStyle(color = Color.Transparent)) { append(".".repeat(MAX_DOTS - dots)) }
        },
        modifier = modifier, color = Wrangler.Primary, fontWeight = FontWeight.Bold, fontSize = 18.sp,
    )
}

/** A classic ASCII spinner: a line turning | / - \ at 0.125 s a step. */
@Composable
private fun AsciiSpinner(modifier: Modifier = Modifier) {
    val frames = "|/-\\"
    var i by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(125)
            i = (i + 1) % frames.length
        }
    }
    Text(
        frames[i].toString(), modifier = modifier, color = Wrangler.Primary,
        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 18.sp,
    )
}

/** A turtle this scan heard: full-strength pink-tint card, green edge. */
@Composable
private fun TurtleRow(t: FoundTurtle, onPick: (FoundTurtle) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onPick(t) },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Wrangler.PinkTint),
        border = BorderStroke(2.dp, Wrangler.Accent),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("🐢 ${t.name}", fontWeight = FontWeight.Bold, color = Wrangler.Ink, fontSize = 17.sp)
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = Wrangler.Fuchsia)) { append("● ") }
                        append("In range" + if (t.bonded) " · Paired" else "")
                    },
                    color = Wrangler.Primary, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                )
                Muted(t.address)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Connect ›", color = Wrangler.Primary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Muted("${t.rssi} dBm")
            }
        }
    }
}

/** Shown when a scan finds nothing: one faded card per remembered turtle,
 *  so none of them reads as a turtle that's here now. */
@Composable
private fun LastSeenCards(lastSeen: List<LastSeen>) {
    val fmt = remember { SimpleDateFormat("d MMM HH:mm", Locale.getDefault()) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(lastSeen.take(5), key = { it.address }) { s ->
            WCard(Modifier.alpha(0.6f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🐢 ${s.name}", fontWeight = FontWeight.Bold, color = Wrangler.Ink, fontSize = 17.sp,
                        modifier = Modifier.weight(1f))
                    Text(
                        "Not in range", color = Wrangler.TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.background(Wrangler.CardBorder, RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row {
                    Muted("Last seen ${fmt.format(Date(s.seenAtMs))}")
                    Spacer(Modifier.weight(1f))
                    Muted("Battery: ${s.socPct?.let { "$it%" } ?: "—"}")
                }
            }
        }
    }
}
