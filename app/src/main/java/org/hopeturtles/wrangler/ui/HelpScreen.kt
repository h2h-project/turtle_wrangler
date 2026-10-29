package org.hopeturtles.wrangler.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.hopeturtles.wrangler.R
import org.hopeturtles.wrangler.ui.theme.LightPalette
import org.hopeturtles.wrangler.ui.theme.Wrangler
import org.hopeturtles.wrangler.ui.theme.setDarkMode

/**
 * The scan screen's circled buttons are a muted pale green, not white: the
 * palette's light-mode `light` (#C0E3CB). Fixed, because the contours under
 * them are green in both themes.
 */
private val CircleTint = LightPalette.light

/** A small letter in a thin circle (the scan screen's ⓘ and ?). */
@Composable
fun CircleGlyphButton(glyph: String, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CircleButton(description, onClick, modifier) {
        Text(glyph, color = CircleTint, fontWeight = FontWeight.Bold, fontSize = 16.sp,
            fontFamily = FontFamily.SansSerif)
    }
}

/**
 * Light/dark in a thin circle: shows the moon in light mode and the
 * sun in dark mode (the mode a tap switches to). Same setting as Settings.
 */
@Composable
fun ThemeToggleButton(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val dark = isSystemInDarkTheme()
    CircleButton(if (dark) "Switch to light mode" else "Switch to dark mode",
        onClick = { setDarkMode(ctx, !dark) }, modifier) {
        Icon(painterResource(if (dark) R.drawable.ic_sun else R.drawable.ic_moon), contentDescription = null,
            tint = CircleTint, modifier = Modifier.size(16.dp))
    }
}

/** A 30dp thin circle inside a 48dp touch target. */
@Composable
private fun CircleButton(
    description: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier.size(48.dp).clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(30.dp).border(BorderStroke(1.5.dp, CircleTint), CircleShape),
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

/** The white × that closes a full-screen page (About, Help). */
@Composable
fun CloseButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(28.dp))
    }
}

/**
 * How to pair a turtle with this phone, from the scan screen's ? (the back
 * of the card), on the theme's solid green; × or Back closes it. The steps
 * follow turtleOS's Bluetooth screen (GATT contract v1, "Security" and
 * "Wrangle window"): the turtle only accepts pairing while that screen shows.
 */
@Composable
fun PairingHelp(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    Box(
        Modifier.fillMaxSize()
            .background(Wrangler.Primary)
            // Swallow taps so they don't reach the scan screen underneath.
            .clickable(interactionSource = null, indication = null, onClick = {})
            .safeDrawingPadding(),
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp).padding(top = 56.dp, bottom = 32.dp),
        ) {
            Text("Pairing a turtle", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 26.sp)
            Spacer(Modifier.height(8.dp))
            HelpPara("The first time you connect, your phone and the turtle pair: they swap keys " +
                "so that only paired phones can send the turtle commands. You only do this once.")

            HelpStep(1, "Open the turtle's Bluetooth screen",
                "Triple-click the turtle's button. Its Bluetooth screen shows \"Open\" and a countdown " +
                    "while the turtle can be found. If it says \"Off\", double-click to turn Bluetooth on.")
            HelpStep(2, "Scan and tap the turtle",
                "Stay within a few metres. Tap Scan for Turtles, then tap the turtle when it appears " +
                    "in the list.")
            HelpStep(3, "Enter the code",
                "Android asks for a pairing code. The turtle shows a 6-digit code on its Bluetooth " +
                    "screen: type it in. Keep that screen open until pairing finishes; the turtle only " +
                    "accepts pairing while it's showing.")
            HelpStep(4, "Done",
                "Next time, the phone connects without a code.")

            Spacer(Modifier.height(16.dp))
            Text("If it doesn't work", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(4.dp))
            HelpBullet("No turtles found? The turtle can only be found for a few minutes after it " +
                "starts, wakes, or opens its Bluetooth screen. Triple-click to open the screen again.")
            HelpBullet("A sleeping turtle turns Bluetooth off. Wake it first.")
            HelpBullet("Connects then drops straight away? The turtle may have forgotten this phone " +
                "(\"Forget phones\" on its Bluetooth screen). Forget the old pairing when the app " +
                "offers to, or in your phone's Bluetooth settings, then pair again.")
        }
        CloseButton(onClose, Modifier.align(Alignment.TopEnd).padding(4.dp))
    }
}

@Composable
private fun HelpPara(text: String) {
    Text(text, color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp, lineHeight = 21.sp)
}

/** A numbered step: the number in a white circle, a bold title, then the detail. */
@Composable
private fun HelpStep(n: Int, title: String, body: String) {
    Row(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Box(
            Modifier.size(28.dp).border(BorderStroke(1.5.dp, Color.White), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("$n", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Spacer(Modifier.height(2.dp))
            HelpPara(body)
        }
    }
}

@Composable
private fun HelpBullet(text: String) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text("•", color = Color.White, fontSize = 15.sp, modifier = Modifier.width(16.dp))
        HelpPara(text)
    }
}
