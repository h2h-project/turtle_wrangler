package org.hopeturtles.wrangler.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.hopeturtles.wrangler.ui.theme.Wrangler

private const val GITHUB_URL = "https://github.com/h2h-project"

private const val ABOUT_TEXT =
    "The Human2Human project aims to bring hope and humanity to our fellow humans in the most " +
        "hurting and isolated places on the planet — in a way that doesn't trouble the health and " +
        "happiness of animals, fish and other our fellow creatures in the ecosystem. To do so, we've " +
        "developed the hope turtle and the wrangler app to manage it along Earthen, humanitarian and " +
        "open source principles."

/**
 * The About page, from the scan screen's ⓘ (the back of the card). The
 * splash's layout on the theme's solid green: icon and wordmark, what the
 * project is for, then the h2h footer and a GitHub link (opens the browser;
 * the app itself still only goes online for map tiles). × or Back closes it.
 */
@Composable
fun AboutScreen(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val uri = LocalUriHandler.current
    Box(
        Modifier.fillMaxSize().background(Wrangler.Primary)
            // Swallow taps so they don't reach the scan screen underneath.
            .clickable(interactionSource = null, indication = null, onClick = {})
            .safeDrawingPadding(),
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp).padding(top = 72.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppIconAndWordmark()
            Text(
                ABOUT_TEXT, color = Color.White.copy(alpha = 0.9f), fontSize = 15.sp, lineHeight = 22.sp,
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 28.dp),
            )
            Spacer(Modifier.height(48.dp))
            H2hFooter(Modifier.fillMaxWidth())
            OutlinedButton(
                onClick = { runCatching { uri.openUri(GITHUB_URL) } },
                border = BorderStroke(1.dp, Color.White),
                modifier = Modifier.padding(top = 16.dp),
            ) {
                Text("GitHub", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
        CloseButton(onClose, Modifier.align(Alignment.TopEnd).padding(4.dp))
    }
}
