package org.hopeturtles.wrangler.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.hopeturtles.wrangler.Notice
import org.hopeturtles.wrangler.ShoreList
import org.hopeturtles.wrangler.ShoreView
import org.hopeturtles.wrangler.ble.NavState
import org.hopeturtles.wrangler.shore.ShoreDetail
import org.hopeturtles.wrangler.shore.ShoreSession
import org.hopeturtles.wrangler.shore.ShoreTurtle
import org.hopeturtles.wrangler.ui.theme.Wrangler
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Shore data (app plan Phase 8): turtles out of Bluetooth range, as they last
// reported to hopeturtles.org over WiFi. Read-only, and every screen says
// "via hopeturtles.org" with the report's time, so nothing here reads as live.

/** "14:05" today, else "3 Oct 14:05" (phone's zone). */
fun shoreTime(unixS: Long): String {
    val d = Date(unixS * 1000)
    val today = SimpleDateFormat("yyyyMMdd", Locale.US).let { it.format(d) == it.format(Date()) }
    return SimpleDateFormat(if (today) "HH:mm" else "d MMM HH:mm", Locale.getDefault()).format(d)
}

/** "just now" · "12 min ago" · "3 h ago" · "2 d ago". */
fun ago(unixS: Long, nowMs: Long = System.currentTimeMillis()): String {
    val s = nowMs / 1000 - unixS
    return when {
        s < 60 -> "just now"
        s < 3_600 -> "${s / 60} min ago"
        s < 86_400 -> "${s / 3_600} h ago"
        else -> "${s / 86_400} d ago"
    }
}

private fun stateWords(s: String?): String? =
    s?.let { runCatching { NavState.valueOf(it) }.getOrNull() }?.let { Format.navState(it) } ?: s

/** The scan screen's Connect to Server, before logging in. */
@Composable
fun ShoreLoginDialog(notice: Notice?, busy: Boolean, onLogin: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Connect to Server", fontWeight = FontWeight.Bold, color = Wrangler.Ink) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Log in with your Buwana account to see your turtles that report to " +
                    "hopeturtles.org over WiFi, wherever they are.", color = Wrangler.Text)
                Text("This is read-only: it shows each turtle's last report. Commands still " +
                    "need Bluetooth, near the turtle.", color = Wrangler.TextMuted, fontSize = 13.sp)
                if (busy) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = Wrangler.Primary, strokeWidth = 2.dp)
                    Text("  Logging in…", color = Wrangler.Ink, fontSize = 14.sp)
                } else notice?.let { Text(it.text, color = if (it.ok) Wrangler.Ink else Wrangler.PinkDark, fontSize = 14.sp) }
            }
        },
        confirmButton = {
            TextButton(onClick = onLogin, enabled = !busy) {
                Text("Log in with Buwana", color = Wrangler.Fuchsia, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Not now", color = Wrangler.TextMuted) }
        },
        containerColor = Wrangler.Surface,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShoreTopBar(title: String, loading: Boolean, onRefresh: () -> Unit, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(title, fontWeight = FontWeight.Bold, color = Color.White) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
        },
        actions = {
            if (loading) CircularProgressIndicator(Modifier.padding(end = 14.dp).size(20.dp),
                color = Color.White, strokeWidth = 2.dp)
            else IconButton(onClick = onRefresh) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh", tint = Color.White)
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Wrangler.Primary),
    )
}

/** The turtles this Buwana account manages (all of them for an admin), as hopeturtles.org last heard them. */
@Composable
fun MyTurtlesScreen(
    session: ShoreSession, list: ShoreList, notice: Notice?,
    onOpen: (ShoreTurtle) -> Unit, onRefresh: () -> Unit, onLogout: () -> Unit, onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { if (list.atMs == 0L) onRefresh() }
    Scaffold(
        topBar = { ShoreTopBar("My turtles", list.loading, onRefresh, onBack) },
        containerColor = Wrangler.Background,
    ) { pad ->
        // No top padding: the account header hangs straight off the top bar,
        // and scrolls away with the list. Everything else keeps the side gutter.
        val side = Modifier.padding(horizontal = 16.dp)
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { ShoreAccountHeader(session, onLogout) }
            notice?.let { item { Box(side) { NoticeCard(it, null) } } }
            if (list.atMs > 0 && list.turtles.isEmpty()) item {
                WCard(side) {
                    CardLabel("No turtles yet")
                    Muted("No turtles are managed by this account on hopeturtles.org. A turtle's " +
                        "manager is set on the website.")
                }
            }
            items(list.turtles, key = { it.id }) { t -> ShoreTurtleRow(t, side) { onOpen(t) } }
            if (list.turtles.isNotEmpty()) item {
                Box(side) {
                    Muted("Last reports via hopeturtles.org, not live. To command a turtle, connect over Bluetooth.")
                }
            }
        }
    }
}

/**
 * Who's logged in, in the top bar's green: part of the header, hanging off
 * it with rounded bottom corners. A list item, so it scrolls up with the list.
 */
@Composable
private fun ShoreAccountHeader(session: ShoreSession, onLogout: () -> Unit) {
    val who = listOfNotNull(session.user.emoji, session.user.firstName).joinToString(" ")
        .ifEmpty { "Buwana #${session.user.buwanaId}" }
    Column(
        Modifier.fillMaxWidth()
            .background(Wrangler.Primary, RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 18.dp),
    ) {
        Text("Logged in as $who", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
        Text(if (session.user.admin) "Admin: you see every turtle on hopeturtles.org."
            else "You see the turtles your account manages on hopeturtles.org.",
            color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onLogout, modifier = Modifier.fillMaxWidth(),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
        ) {
            Text("Log out", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ShoreTurtleRow(t: ShoreTurtle, modifier: Modifier, onClick: () -> Unit) {
    WCard(modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🐢 ${t.name}", fontWeight = FontWeight.Bold, color = Wrangler.Ink, fontSize = 17.sp,
                modifier = Modifier.weight(1f))
            Text("View ›", color = Wrangler.Primary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        t.missionName?.let { Muted("Mission: $it") }
        Spacer(Modifier.height(4.dp))
        Row {
            Muted(t.lastReportAt?.let { "Last report ${shoreTime(it)} (${ago(it)})" } ?: "Never reported")
            Spacer(Modifier.weight(1f))
            Muted("Battery: ${t.battPct?.let { "%.0f%%".format(it) } ?: "—"}")
        }
        stateWords(t.machineState)?.let { Muted(it) }
    }
}

/** One turtle's last report: where it was, its trail and its readings. No commands. */
@Composable
fun ShoreTurtleScreen(view: ShoreView, notice: Notice?, onRefresh: () -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    Scaffold(
        topBar = { ShoreTopBar(view.name, view.loading, onRefresh, onBack) },
        containerColor = Wrangler.Background,
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            notice?.let { NoticeCard(it, null) }
            val d = view.detail
            if (d == null) {
                if (!view.loading) Muted("Nothing to show yet. Tap refresh to try again.")
                return@Column
            }
            ShoreBanner(d)
            ShoreMapCard(view, d)
            ShoreReadingCard(d)
            ShoreTargetsCard(d)
        }
    }
}

@Composable
private fun ShoreBanner(d: ShoreDetail) {
    val r = d.reading
    WCard {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = Wrangler.TextMuted)) { append("● ") }
                append("via hopeturtles.org")
                r?.receivedAt?.let { append(" · last report ${shoreTime(it)}") }
            },
            color = Wrangler.Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp,
        )
        Muted(when {
            r == null -> "This turtle hasn't reported to hopeturtles.org yet."
            r.receivedAt != null -> "Received ${ago(r.receivedAt)}" +
                (r.recordedAt?.takeIf { it != r.receivedAt }?.let { " · measured ${shoreTime(it)} by the turtle's clock" } ?: "") + "."
            else -> "Received at an unknown time."
        })
        Muted("Not a live reading. To command this turtle, connect over Bluetooth near it.")
    }
}

@Composable
private fun ShoreMapCard(view: ShoreView, d: ShoreDetail) {
    val r = d.reading
    val pos = d.position
    val open = r?.journeyId
    val scene = MapScene(
        turtle = pos,
        // Drawn faded when the newest report had no fix and this is an older one.
        stale = r?.at == null,
        set = d.setDestination, mission = d.mission,
        departure = d.setDeparture.takeIf { open != null },
        trail = view.track.map { it.p },
        arrival = d.setArrival.takeIf { open == null },
        fitTrail = true,
    )
    WCard {
        CardLabel("Map")
        Spacer(Modifier.height(8.dp))
        TurtleMap(scene, Modifier.fillMaxWidth().height(280.dp), interactive = true, follow = true)
        Spacer(Modifier.height(8.dp))
        Legend(scene, past = true)
        Muted(when {
            pos == null -> "No GPS fix has reached hopeturtles.org yet."
            r?.at == null -> "Position: the last fix, ${d.lastFix?.recordedAt?.let { shoreTime(it) } ?: "time unknown"} " +
                "(the newest report had none)."
            else -> "Position from the turtle's own GPS, never this phone's."
        })
        Muted(if (view.track.isEmpty()) "Trail: none on hopeturtles.org."
            else "Trail: ${view.track.size} reports from the day before the last fix.")
        Muted(MAP_ATTRIBUTION)
    }
}

@Composable
private fun ShoreReadingCard(d: ShoreDetail) {
    val r = d.reading ?: return
    val v = r.values
    WCard {
        CardLabel("Last report")
        Field("State", stateWords(r.machineState))
        Field("Position", Format.latLon(d.position?.lat, d.position?.lon))
        Field("Heading", v["imu_heading"]?.let { "%.0f°".format(it) })
        Field("Battery", v["ina_batt_pct"]?.let { "%.0f%%".format(it) })
        Field("Voltage", v["ina_bus_v"]?.let { "%.2f V".format(it) })
        // ina_current_ma keeps the turtle's sign: negative = charging.
        val ma = v["ina_current_ma"]?.let { Math.round(it).toInt() }
        Field("Current", listOfNotNull(Format.chargeWord(Format.charge(ma)), Format.current(ma))
            .joinToString(" · ").ifEmpty { null })
        Field("Bottle air", v["aht_temp"]?.let { Format.celsius(it) })
        Field("Bottle humidity", v["aht_humidity"]?.let { "%.0f %%RH".format(it) })
        Field("Journey", r.journeyId?.let { "Open since ${shoreTime(it)}" } ?: "None")
    }
}

@Composable
private fun ShoreTargetsCard(d: ShoreDetail) {
    if (d.mission == null && d.missionName == null && d.setDestination == null) return
    WCard {
        CardLabel("Targets")
        if (d.missionName != null || d.mission != null) Field("Mission", listOfNotNull(
            d.missionName, Format.latLon(d.mission?.lat, d.mission?.lon)).joinToString(" · "))
        Field("Your target", Format.latLon(d.setDestination?.lat, d.setDestination?.lon))
        d.setArrival?.let { Field("Last arrival", Format.latLon(it.lat, it.lon)) }
        Muted("As the turtle last told hopeturtles.org. Change targets over Bluetooth.")
    }
}
