package org.hopeturtles.wrangler.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.hopeturtles.wrangler.ble.Op
import org.hopeturtles.wrangler.ble.ResultCode
import org.hopeturtles.wrangler.ui.theme.Wrangler

// The turtle's own button timing (turtleOS src/input/button.py).
private const val CLICK_WINDOW_MS = 500L
private const val HOLD_MS = 3_000L
private const val MAX_CLICKS = 5
private const val HOLD = 0

private const val LABEL = "Action button"
private val GESTURES = listOf("hold", "single click", "double click", "triple click", "quadruple click", "five clicks")

/** Wait for finger [id] to lift, keeping its moves from scrolling the page. */
private suspend fun AwaitPointerEventScope.released(id: PointerId) {
    while (true) {
        val c = awaitPointerEvent().changes.firstOrNull { it.id == id } ?: return
        c.consume()
        if (!c.pressed) return
    }
}

/**
 * The turtle's action button (BUTTON_PRESS), on the green panel: click it
 * 1–5 times or hold it 3 s, and the turtle does what its own button does on
 * the screen it's showing. The gesture is timed here, with the button's own
 * rules, and sent whole, so a slow link can't split a double click.
 */
@Composable
fun ActionButton(canCommand: Boolean, busy: String?, run: RunCommand, say: (String, Boolean) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var down by remember { mutableStateOf(false) }
    var clicks by remember { mutableIntStateOf(0) }
    var queued by remember { mutableStateOf<Int?>(null) }
    val usable = canCommand && (busy == null || busy == LABEL)
    val canPress by rememberUpdatedState(usable)

    // One command at a time: a gesture made while the last is on its way waits for it.
    LaunchedEffect(queued, busy, canCommand) {
        val n = queued ?: return@LaunchedEffect
        if (!canCommand) queued = null
        else if (busy == null) {
            queued = null
            run(LABEL, Op.BUTTON_PRESS, byteArrayOf(n.toByte())) { r ->
                when (r.code) {
                    ResultCode.OK -> say("$LABEL: ${GESTURES[n]}.", true)
                    ResultCode.BUSY -> say("The turtle hasn't taken the last press yet. Try again.", false)
                    ResultCode.UNKNOWN_OPCODE ->
                        say("This turtle's firmware has no remote button. Update turtleOS to 2.7.4 or later.", false)
                    else -> {}
                }
            }
        }
    }

    Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val shape = RoundedCornerShape(26.dp)
        Box(
            Modifier.fillMaxWidth().height(52.dp).clip(shape)
                .background(if (down) Wrangler.Fuchsia else Color.White.copy(alpha = if (usable) 0.15f else 0.05f))
                .border(2.dp, Color.White.copy(alpha = if (usable) 1f else 0.4f), shape)
                .semantics {
                    role = Role.Button
                    if (usable) onClick("Single click") { queued = 1; true } else disabled()
                }
                .pointerInput(Unit) {
                    var emit: Job? = null
                    awaitEachGesture {
                        val first = awaitFirstDown()
                        if (!canPress) return@awaitEachGesture
                        first.consume()                  // a hold mustn't turn into a scroll
                        emit?.cancel()
                        down = true
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        try {
                            if (withTimeoutOrNull(HOLD_MS) { released(first.id); true } == null) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                down = false
                                clicks = 0
                                queued = HOLD            // at 3 s, not on release, like the button
                                released(first.id)
                            } else {
                                clicks++
                                if (clicks >= MAX_CLICKS) { queued = clicks; clicks = 0 }
                                else emit = scope.launch {
                                    delay(CLICK_WINDOW_MS)
                                    queued = clicks
                                    clicks = 0
                                }
                            }
                        } finally {
                            down = false
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Text("Action Button", color = Color.White.copy(alpha = if (usable) 1f else 0.5f),
                fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        Text(when {
            clicks > 0 -> if (clicks == 1) "1 click…" else "$clicks clicks…"
            down -> "Keep holding for 3 s for a long press…"
            else -> "Works like the turtle's own button: click 1 to 5 times, or hold for 3 s."
        }, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
    }
}
