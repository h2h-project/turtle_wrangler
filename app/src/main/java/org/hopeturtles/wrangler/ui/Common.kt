package org.hopeturtles.wrangler.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.hopeturtles.wrangler.R
import org.hopeturtles.wrangler.ui.theme.Wrangler

/**
 * Top bar on every screen: title, link status, settings gear top-right.
 * White on the landing screen's green, so the app's top-level chrome reads
 * as one with the splash and scan screens.
 * With [onStatusClick] the status becomes a button (e.g. "Disconnected · Scan").
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WranglerTopBar(
    title: String, status: String?, statusOk: Boolean, onSettings: () -> Unit,
    onStatusClick: (() -> Unit)? = null, statusAction: String = "Scan",
    connected: Boolean? = null,
    settingsOpen: Boolean = false,
    subtitle: String? = null,
    onLogo: (() -> Unit)? = null,
    linkDot: LinkDot? = null,
    onTitle: (() -> Unit)? = null,
) {
    // With a [subtitle] (a turtle's section), the section sits beside the
    // logo with the link status, and the turtle's name beside the gear.
    // [onLogo]: tapping the turtle or the section name opens (or closes) the helm.
    // [onTitle]: tapping the turtle's name (or its link bullet) opens Diagnostics.
    val titleEnd = subtitle != null
    @Composable
    fun Status() {
        if (status != null && onStatusClick != null) {
            OutlinedButton(
                onClick = onStatusClick,
                border = BorderStroke(1.dp, Color.White),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                modifier = Modifier.height(34.dp),
            ) {
                Text("○ $status · $statusAction", color = Color.White, fontSize = 13.sp,
                    fontWeight = FontWeight.Bold)
            }
        } else if (status != null) {
            Text(
                (if (statusOk) "● " else "○ ") + status,
                color = if (statusOk) Color.White else Color.White.copy(alpha = 0.7f),
                fontSize = 13.sp, fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(4.dp))
        }
    }
    TopAppBar(
        title = {
            // The turtle and the section name are one button; the status beside them has its own.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.height(48.dp).clip(RoundedCornerShape(8.dp))
                        .then(if (onLogo != null) Modifier.clickable(onClickLabel = "Sections menu", onClick = onLogo)
                            else Modifier),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                // The smiling ASCII turtle (resources/turtle-logo.svg), white on
                // the green bar: solid = connected, faded = not.
                if (connected != null) Icon(
                    painterResource(R.drawable.turtle_logo),
                    contentDescription = if (connected) "Connected" else "Not connected",
                    tint = if (connected) Color.White else Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.size(width = 40.dp, height = 23.dp),
                )
                if (connected != null) Spacer(Modifier.width(12.dp))
                Text(subtitle ?: title, fontWeight = FontWeight.Bold, color = Color.White,
                    fontSize = if (titleEnd) 17.sp else 18.sp, maxLines = 1,
                    modifier = Modifier.padding(end = if (onLogo != null) 6.dp else 0.dp))
                }
                if (titleEnd) {
                    Spacer(Modifier.width(4.dp))
                    Status()
                }
            }
        },
        actions = {
            if (titleEnd) {
                Row(
                    Modifier.height(48.dp).clip(RoundedCornerShape(8.dp))
                        .then(if (onTitle != null) Modifier.clickable(onClickLabel = "Open Diagnostics", onClick = onTitle)
                            else Modifier),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    linkDot?.let { LinkBullet(it) }
                    Text(title, color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = if (linkDot == null) 8.dp else 0.dp, end = 4.dp)
                            .widthIn(max = 140.dp))
                }
            } else Status()
            // Highlighted while Settings is open (it's not a tab, so no tab is).
            IconButton(
                onClick = onSettings,
                colors = if (settingsOpen) IconButtonDefaults.iconButtonColors(containerColor = Color.White.copy(alpha = 0.2f))
                    else IconButtonDefaults.iconButtonColors(),
            ) {
                Icon(Icons.Filled.Settings, contentDescription = if (settingsOpen) "Close settings" else "Settings",
                    tint = Color.White)
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Wrangler.Primary),
    )
}

/** The link bullet before the turtle's name. [LIVE] = connected with fresh data; [CONNECTED] = linked, but the data is stale. */
enum class LinkDot { LIVE, CONNECTED, CONNECTING, OFF }

/**
 * Fuchsia with a slow heartbeat while the link is live, flashing fast while
 * connecting, still when the link is up but nothing fresh has arrived, and
 * grey when not connected. Only the moving states run an animation.
 */
@Composable
private fun LinkBullet(dot: LinkDot) {
    val desc = when (dot) {
        LinkDot.LIVE -> "Connected, live"
        LinkDot.CONNECTED -> "Connected, no recent data"
        LinkDot.CONNECTING -> "Connecting"
        LinkDot.OFF -> "Not connected"
    }
    val motion = when (dot) {
        LinkDot.LIVE -> {
            // Lub-dub, then a rest.
            val beat = rememberInfiniteTransition(label = "heartbeat").animateFloat(
                initialValue = 1f, targetValue = 1f,
                animationSpec = infiniteRepeatable(keyframes {
                    durationMillis = 1_800
                    1f at 0
                    1.6f at 150
                    1.05f at 320
                    1.35f at 470
                    1f at 750
                }), label = "heartbeat",
            )
            Modifier.graphicsLayer { scaleX = beat.value; scaleY = beat.value }
        }
        LinkDot.CONNECTING -> {
            val flash = rememberInfiniteTransition(label = "linkFlash").animateFloat(
                initialValue = 1f, targetValue = 0.15f,
                animationSpec = infiniteRepeatable(tween(220), RepeatMode.Reverse), label = "linkFlash",
            )
            Modifier.graphicsLayer { alpha = flash.value }
        }
        else -> Modifier
    }
    Box(Modifier.padding(start = 8.dp, end = 6.dp).size(9.dp).then(motion)
        .background(if (dot == LinkDot.OFF) Color(0xFFB0B7B2) else Wrangler.Fuchsia, CircleShape)
        .semantics { contentDescription = desc })
}

/** The app's switches: green when on; a 50% grey track with a white thumb when off (light mode). */
@Composable
fun wranglerSwitchColors() = SwitchDefaults.colors(
    checkedTrackColor = Wrangler.Primary,
    uncheckedTrackColor = Wrangler.SwitchTrack,
    uncheckedBorderColor = Wrangler.SwitchTrack,
    uncheckedThumbColor = Wrangler.SwitchThumb,
)

/** Card colour; Settings provides its own pale green. Unspecified = the theme's surface. */
val LocalCardColor = staticCompositionLocalOf { Color.Unspecified }

/** White card with the site's thin green-grey border. */
@Composable
fun WCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = LocalCardColor.current.takeOrElse { Wrangler.Surface }),
        border = BorderStroke(1.dp, Wrangler.CardBorder),
    ) {
        Column(Modifier.padding(14.dp), content = content)
    }
}

/**
 * The green panel at the top of each section: the top bar's green,
 * hanging from the bar edge to edge with rounded bottom corners. White on
 * green; what sits inside it brings its own light frame (map, dial).
 */
@Composable
fun TopPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth()
            .background(Wrangler.Primary, RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        content = content,
    )
}

@Composable
fun CardLabel(text: String) {
    Text(text, fontWeight = FontWeight.Bold, color = Wrangler.Ink, fontSize = 15.sp)
}

/** A card title with a status pill at the right: green when [ok], pink tint when not. */
@Composable
fun CardLabelWithPill(text: String, pill: String?, ok: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontWeight = FontWeight.Bold, color = Wrangler.Ink, fontSize = 15.sp,
            modifier = Modifier.weight(1f))
        if (pill != null) Text(
            pill, color = if (ok) Wrangler.Positive else Wrangler.PinkDark,
            fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier
                .background(if (ok) Wrangler.Light else Wrangler.PinkTint, RoundedCornerShape(50))
                .padding(horizontal = 10.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun Muted(text: String) {
    Text(text, color = Wrangler.TextMuted, fontSize = 13.sp)
}

/** A label: value row; null values show "—" (never a sentinel number). */
@Composable
fun Field(label: String, value: String?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Wrangler.TextMuted, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(value ?: "—", color = Wrangler.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** Pink ghost button: the accent for a notable action. */
@Composable
fun PinkButton(text: String, onClick: () -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, if (enabled) Wrangler.Pink else Wrangler.CardBorder),
    ) {
        Text(text, color = if (enabled) Wrangler.PinkDark else Wrangler.TextMuted, fontWeight = FontWeight.Bold)
    }
}

/** Solid fuchsia button: the one thing to do next (Start journey, Embark!). */
@Composable
fun FuchsiaButton(text: String, onClick: () -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier) {
    androidx.compose.material3.Button(
        onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth().height(48.dp),
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = Wrangler.Fuchsia, contentColor = Color.White),
    ) {
        Text(text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

@Composable
fun GreenOutlineButton(text: String, onClick: () -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, Wrangler.Light),
    ) {
        Text(text, color = Wrangler.Ink, fontWeight = FontWeight.Bold)
    }
}

/** Solid lightning bolt — charging (same meaning as the OLED's bolt). */
@Composable
fun Bolt(size: androidx.compose.ui.unit.Dp = 14.dp, color: androidx.compose.ui.graphics.Color = Wrangler.Primary) {
    androidx.compose.foundation.Canvas(Modifier.width(size).height(size)) {
        val w = this.size.width; val h = this.size.height
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.62f, 0f); lineTo(w * 0.12f, h * 0.58f); lineTo(w * 0.46f, h * 0.58f)
            lineTo(w * 0.36f, h); lineTo(w * 0.88f, h * 0.40f); lineTo(w * 0.54f, h * 0.40f); close()
        }
        drawPath(p, color)
    }
}

/** "⚡ Charging" / "Discharging" / "Idle" from the INA219 current. */
@Composable
fun ChargeLine(ma: Int?) {
    val c = Format.charge(ma) ?: return
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (c == Format.Charge.CHARGING) {
            Bolt()
            Spacer(Modifier.width(4.dp))
        }
        Text(Format.chargeWord(c)!!, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            color = if (c == Format.Charge.CHARGING) Wrangler.Primary else Wrangler.TextMuted)
    }
}

/** What the last command did, as a card (pink text = it failed). */
@Composable
fun NoticeCard(notice: org.hopeturtles.wrangler.Notice?, busy: String?) {
    val text = busy?.let { "$it…" } ?: notice?.text ?: return
    val ok = busy != null || notice?.ok == true
    WCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (busy != null) {
                androidx.compose.material3.CircularProgressIndicator(
                    Modifier.width(16.dp).height(16.dp), color = Wrangler.Primary, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(text, color = if (ok) Wrangler.Ink else Wrangler.PinkDark, fontSize = 14.sp)
        }
    }
}

/** Yes/no before anything that changes where the turtle goes. The yes is fuchsia: a priority action. */
@Composable
fun ConfirmDialog(
    title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit,
    dismiss: String = "Cancel",
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold, color = Wrangler.Ink) },
        text = { Text(body, color = Wrangler.Text) },
        confirmButton = {
            androidx.compose.material3.Button(
                onClick = { onDismiss(); onConfirm() },
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = Wrangler.Fuchsia, contentColor = Color.White),
            ) {
                Text(confirm, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(dismiss, color = Wrangler.TextMuted)
            }
        },
        containerColor = Wrangler.Surface,
    )
}

/**
 * The turtle's battery icon, as on its OLED: an outline with up to five
 * bars, one per 20 % ([Format.batteryBands]). At one bar (20 % or less) it
 * blinks, like the turtle's. Null [pct]: the outline only.
 */
@Composable
fun BatteryLevel(pct: Int?, modifier: Modifier = Modifier) {
    val bands = Format.batteryBands(pct)
    val critical = bands == 1
    val pal = org.hopeturtles.wrangler.ui.theme.LocalWranglerPalette.current   // read here: a Canvas draws outside composition
    val blink by rememberInfiniteTransition(label = "battBlink").animateFloat(
        initialValue = 1f, targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(500, easing = { if (it < 0.5f) 0f else 1f }), RepeatMode.Restart),
        label = "battBlink",
    )
    androidx.compose.foundation.Canvas(modifier.width(34.dp).height(17.dp).semantics {
        contentDescription = pct?.let { "Battery $it percent" } ?: "Battery unknown"
    }) {
        val stroke = 2.dp.toPx()
        val nubW = 3.dp.toPx()
        val bodyW = size.width - nubW
        val ink = pal.ink
        drawRoundRect(ink, topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
            size = androidx.compose.ui.geometry.Size(bodyW - stroke, size.height - stroke),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
        val nubH = size.height * 0.45f
        drawRect(ink, topLeft = androidx.compose.ui.geometry.Offset(bodyW, (size.height - nubH) / 2),
            size = androidx.compose.ui.geometry.Size(nubW, nubH))
        val n = bands ?: 0
        if (n == 0 || (critical && blink < 0.5f)) return@Canvas
        val pad = stroke + 1.5.dp.toPx()
        val gap = 1.5.dp.toPx()
        val barW = (bodyW - 2 * pad - 4 * gap) / 5
        val fill = if (critical) pal.pinkDark else pal.primary
        for (i in 0 until n) {
            drawRect(fill, topLeft = androidx.compose.ui.geometry.Offset(pad + i * (barW + gap), pad),
                size = androidx.compose.ui.geometry.Size(barW, size.height - 2 * pad))
        }
    }
}
