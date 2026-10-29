package org.hopeturtles.wrangler.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.hopeturtles.wrangler.ble.PowerMode
import org.hopeturtles.wrangler.ble.PowerRow
import org.hopeturtles.wrangler.ble.PowerTest
import org.hopeturtles.wrangler.ble.TurtleTelemetry
import org.hopeturtles.wrangler.ui.theme.Wrangler

/** Diagnostics' Bluetooth power test: results, whether it's running, and its two actions. */
data class PowerTestUi(
    val test: PowerTest?,
    /** Phone clock (ms) the turtle should be back by while a test runs; else null. */
    val untilMs: Long?,
    val onRun: (blockS: Int, rounds: Int) -> Unit,
    val onRead: () -> Unit,
)

/** A test length the card offers: [blockS] per block, [rounds] of all seven blocks. */
private enum class PowerRun(val label: String, val blockS: Int, val rounds: Int) {
    QUICK("Quick", 30, 2),
    FULL("Full", 60, 3);

    /** Minutes, as the turtle will report it (7 blocks a round, plus its restarts). */
    val minutes: Int get() = (rounds * 7 * blockS + 10 + 59) / 60
}

/**
 * BLE_POWER_TEST (turtleOS 2.6.4): what each advertising rate costs, so
 * the beacon interval (`ble_beacon_ms`) can be chosen from numbers. "Copy
 * as Markdown" gives rows for the table in docs/bluetooth_strategy.md.
 */
@Composable
fun PowerTestCard(ui: PowerTestUi, tel: TurtleTelemetry, enabled: Boolean) {
    val ctx = LocalContext.current
    var ask by remember { mutableStateOf<PowerRun?>(null) }
    WCard {
        CardLabel("Bluetooth power test")
        Muted("Measures what the turtle's advertising costs with its own battery monitor, to choose how " +
            "often it advertises once its window closes. A bench test: run it on battery (USB unplugged), " +
            "WiFi off, nothing moving.")
        ui.untilMs?.let { until ->
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), color = Wrangler.Primary, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Muted("Running. The turtle comes back by about ${clockHm(until / 1000)}; " +
                    "a click on its button stops the test early.")
            }
        }
        ui.test?.let { t -> PowerResults(t) }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PowerRun.entries.forEach { r ->
                GreenOutlineButton("${r.label} (${r.minutes} min)", { ask = r },
                    enabled = enabled && ui.untilMs == null && tel.status?.ina219Present != false,
                    modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(4.dp))
        GreenOutlineButton("Show last results", ui.onRead, enabled = enabled && ui.untilMs == null)
        ui.test?.let { t ->
            Spacer(Modifier.height(4.dp))
            GreenOutlineButton("Copy as Markdown", {
                ctx.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Bluetooth power test", powerMarkdown(t, tel)))
            })
        }
        if (tel.status?.ina219Present == false) Muted("This turtle has no battery monitor, so it can't run the test.")
    }
    ask?.let { r ->
        ConfirmDialog(
            title = "Run the ${r.label.lowercase()} power test?",
            body = "The turtle drops the Bluetooth link and measures for about ${r.minutes} minutes. " +
                "Meanwhile its autopilot and logging stop and its screen shows the progress. Unplug USB " +
                "first, or the numbers measure the charger. This phone reconnects when it's done.",
            confirm = "Run test",
            onConfirm = { ui.onRun(r.blockS, r.rounds) },
            onDismiss = { ask = null },
        )
    }
}

@Composable
private fun PowerResults(t: PowerTest) {
    val silent = t.silent?.meanMa
    Spacer(Modifier.height(8.dp))
    Muted(buildString {
        append(t.finishedAt?.let { "Measured at ${clockHm(it)}" } ?: "Measured")
        append(", ${t.rounds} round(s) of ${t.blockS} s blocks.")
    })
    if (t.aborted) Text("Stopped early on the turtle; fewer samples than planned.",
        color = Wrangler.PinkDark, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    if (t.rows.any { (it.meanMa ?: 1.0) <= 0.0 }) Text("The turtle was charging (USB plugged in?), so these " +
        "numbers don't measure the battery. Unplug it and run the test again.",
        color = Wrangler.PinkDark, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    t.rows.forEach { r ->
        Field(powerLabel(r), r.meanMa?.let { m ->
            "%.2f mA".format(m) + (r.semMa?.let { " ± %.2f".format(it) } ?: "") +
                (if (r.mode == PowerMode.ADVERTISING && silent != null) "  (+%.2f)".format(m - silent) else "")
        })
    }
    if (t.rows.any { it.disturbed }) Muted("* a phone connected during that block; its numbers may be off.")
    Muted("(+…) is what advertising adds to the radio being on and silent.")
}

private fun powerLabel(r: PowerRow): String = when (r.mode) {
    PowerMode.RADIO_OFF -> "Radio off"
    PowerMode.SILENT -> "On, not advertising"
    PowerMode.ADVERTISING -> "Every ${secs(r.intervalMs)}"
    PowerMode.UNKNOWN -> "Mode ?"
} + if (r.disturbed) " *" else ""

private fun secs(ms: Int): String = if (ms % 1000 == 0) "${ms / 1000} s" else "%.2f s".format(ms / 1000.0)
    .replace(Regex("0+ s$"), " s")

/** Rows for docs/bluetooth_strategy.md's results table, with a line saying where they came from. */
fun powerMarkdown(t: PowerTest, tel: TurtleTelemetry): String {
    val silent = t.silent?.meanMa
    fun n(v: Double?, f: String = "%.2f") = v?.let { f.format(it) } ?: "—"
    val head = "<!-- ${tel.name ?: "turtle"}, turtleOS ${tel.deviceInfo?.firmware ?: "?"}, " +
        (t.finishedAt?.let { java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT)
            .format(java.util.Date(it * 1000)) } ?: "clock not set") +
        ", ${t.rounds} x ${t.blockS} s${if (t.aborted) ", stopped early" else ""} -->"
    return (listOf(head) + t.rows.map { r ->
        val cost = if (silent != null && r.meanMa != null) r.meanMa - silent else null
        val note = listOfNotNull(
            "phone connected mid-block".takeIf { r.disturbed },
            "charging".takeIf { (r.meanMa ?: 1.0) <= 0.0 },
        ).joinToString("; ")
        "| ${powerLabel(r).removeSuffix(" *")} | ${n(r.meanMa)} | ${n(r.semMa)} | " +
            "${if (r.mode == PowerMode.ADVERTISING) n(cost) else "—"} | " +
            "${if (r.mode == PowerMode.ADVERTISING) n(cost?.times(24), "%.0f") else "—"} | " +
            "${r.samples} | ${n(r.batteryV)} | $note |"
    }).joinToString("\n")
}
