package org.hopeturtles.wrangler

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.hopeturtles.wrangler.ui.CardLabel
import org.hopeturtles.wrangler.ui.GreenOutlineButton
import org.hopeturtles.wrangler.ui.BatteryGraphScreen
import org.hopeturtles.wrangler.ui.BottleGraphScreen
import org.hopeturtles.wrangler.ui.JourneyReviewScreen
import org.hopeturtles.wrangler.ui.LiveMapScreen
import org.hopeturtles.wrangler.ui.MapPickerScreen
import org.hopeturtles.wrangler.ui.PowerTestUi
import org.hopeturtles.wrangler.ui.FIND_WIND
import org.hopeturtles.wrangler.ui.RunCommand
import org.hopeturtles.wrangler.ui.Format
import org.hopeturtles.wrangler.ui.Tab
import org.hopeturtles.wrangler.ui.TurtleHome
import org.hopeturtles.wrangler.ble.LatLon
import org.hopeturtles.wrangler.ble.LinkState
import org.hopeturtles.wrangler.ble.Op
import org.hopeturtles.wrangler.ble.Payloads
import kotlinx.coroutines.delay
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import org.hopeturtles.wrangler.ui.Muted
import org.hopeturtles.wrangler.ui.MyTurtlesScreen
import org.hopeturtles.wrangler.ui.ScanScreen
import org.hopeturtles.wrangler.ui.ShoreLoginDialog
import org.hopeturtles.wrangler.ui.ShoreTurtleScreen
import org.hopeturtles.wrangler.ui.SplashScreen
import org.hopeturtles.wrangler.ui.WCard
import org.hopeturtles.wrangler.ui.WranglerTopBar
import org.hopeturtles.wrangler.ui.theme.Wrangler
import org.hopeturtles.wrangler.ui.theme.WranglerTheme

private val BLE_PERMISSIONS = arrayOf(
    Manifest.permission.BLUETOOTH_SCAN,
    Manifest.permission.BLUETOOTH_CONNECT,
)

class MainActivity : ComponentActivity() {
    private val vm: WranglerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            // The manifest keeps uiMode changes in place (no restart), so the
            // bars follow the theme from here.
            val dark = isSystemInDarkTheme()
            LaunchedEffect(dark) {
                // Every screen's top is the landing green: white status-bar icons.
                // The bottom (tab bar, cards) follows the theme.
                val clear = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.dark(clear),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear),
                )
            }
            WranglerTheme(dark) {
                // The splash covers the app while it starts underneath, then fades away.
                // Saveable: a rotation or theme change doesn't replay it.
                var splash by rememberSaveable { mutableStateOf(true) }
                Box(Modifier.fillMaxSize()) {
                    App(vm)
                    if (splash) SplashScreen(onDone = { splash = false })
                }
            }
        }
    }
}

/** Permission and Bluetooth-on gates, then the app proper. */
@Composable
private fun App(vm: WranglerViewModel) {
    val ctx = LocalContext.current
    fun granted() = BLE_PERMISSIONS.all {
        ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
    }
    var hasPermission by remember { mutableStateOf(granted()) }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { hasPermission = granted() }

    // LinkService's "Linked to …" notification. Asked once Bluetooth is
    // allowed; a no doesn't block anything (the service runs regardless).
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(hasPermission) {
        if (hasPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    var btOn by remember { mutableStateOf(vm.scanner.bluetoothOn) }
    val enableLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { btOn = vm.scanner.bluetoothOn }

    when {
        !hasPermission -> Gate(
            title = "Bluetooth permission needed",
            body = "Turtle Wrangler talks to turtles over Bluetooth from a few metres away. " +
                "It needs permission to find and connect to nearby devices. It never uses your location.",
            button = "Allow Bluetooth",
        ) { permLauncher.launch(BLE_PERMISSIONS) }

        !btOn -> Gate(
            title = "Bluetooth is off",
            body = "Turn Bluetooth on to find turtles nearby.",
            button = "Turn on Bluetooth",
        ) { enableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }

        else -> Main(vm)
    }
}

@Composable
private fun Main(vm: WranglerViewModel) {
    val link by vm.connection.collectAsStateWithLifecycle()
    val found by vm.scanner.found.collectAsStateWithLifecycle()
    val scanning by vm.scanner.scanning.collectAsStateWithLifecycle()
    val noTurtles by vm.noTurtles.collectAsStateWithLifecycle()
    val lastSeen by vm.lastSeen.collectAsStateWithLifecycle()
    val bond by vm.bondState.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var showSettings by remember { mutableStateOf(false) }

    val current = link
    if (current == null) {
        LaunchedEffect(Unit) {
            showSettings = false            // a new turtle opens on its tabs, not on Settings
            vm.startScan()
        }
        // Shore data (app plan Phase 8): My turtles and one turtle's last report.
        val session by vm.shoreSession.collectAsStateWithLifecycle()
        val shoreList by vm.shoreList.collectAsStateWithLifecycle()
        val shoreView by vm.shoreView.collectAsStateWithLifecycle()
        val shoreNotice by vm.shoreNotice.collectAsStateWithLifecycle()
        val shoreBusy by vm.shoreBusy.collectAsStateWithLifecycle()
        var myTurtles by rememberSaveable { mutableStateOf(false) }
        var askLogin by rememberSaveable { mutableStateOf(false) }
        val login = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            vm.shoreLoginResult(it.data)
        }
        // Logged in from the dialog: straight on to My turtles.
        LaunchedEffect(session) {
            if (session != null && askLogin) { askLogin = false; myTurtles = true }
        }
        val s = session
        val v = shoreView
        when {
            s != null && v != null -> ShoreTurtleScreen(v, shoreNotice, vm::refreshShoreTurtle, vm::closeShoreTurtle)
            s != null && myTurtles -> MyTurtlesScreen(
                s, shoreList, shoreNotice, onOpen = vm::openShoreTurtle, onRefresh = vm::refreshShoreList,
                onLogout = { vm.shoreLogout(); myTurtles = false }, onBack = { myTurtles = false },
            )
            else -> ScanScreen(
                found, scanning, noTurtles, lastSeen,
                onScan = vm::startScan, onCancel = vm::stopScan, onPick = vm::connect,
                onServer = {
                    if (s != null) { myTurtles = true; vm.refreshShoreList() } else askLogin = true
                },
            )
        }
        if (askLogin && session == null) ShoreLoginDialog(
            shoreNotice, shoreBusy,
            onLogin = { vm.shoreLoginIntent()?.let(login::launch) },
            onDismiss = { askLogin = false },
        )
    } else {
        val state by current.state.collectAsStateWithLifecycle()
        val tel by current.telemetry.collectAsStateWithLifecycle()
        val handshake by current.handshake.collectAsStateWithLifecycle()
        val batt by vm.battHistory.collectAsStateWithLifecycle()
        var tab by rememberSaveable { mutableStateOf(Tab.DASHBOARD) }
        // Re-evaluate "live" every second: connected AND updated recently.
        val now by produceState(System.currentTimeMillis()) {
            while (true) { delay(1_000); value = System.currentTimeMillis() }
        }
        val live = state is LinkState.Ready && tel.lastUpdateMs > 0 &&
            now - tel.lastUpdateMs < Format.LIVE_STALE_MS
        val env by vm.envHistory.collectAsStateWithLifecycle()
        val stampLog by vm.stampLog.collectAsStateWithLifecycle()
        val powerTest by vm.powerTest.collectAsStateWithLifecycle()
        val powerTestUntil by vm.powerTestUntil.collectAsStateWithLifecycle()
        var showBattery by rememberSaveable { mutableStateOf(false) }
        var showBottle by rememberSaveable { mutableStateOf(false) }
        var showMap by rememberSaveable { mutableStateOf(false) }
        var showLiveMap by rememberSaveable { mutableStateOf(false) }
        var pickFrom by remember { mutableStateOf<LatLon?>(null) }
        var journeySetup by rememberSaveable { mutableStateOf(false) }
        val trail by vm.trail.collectAsStateWithLifecycle()
        val journeys by vm.journeys.collectAsStateWithLifecycle()
        var review by rememberSaveable { mutableStateOf<Long?>(null) }
        val run: RunCommand = { label, op, payload, onResult -> vm.command(label, op, payload, onResult = onResult) }
        val quietRun: RunCommand = { label, op, payload, onResult ->
            vm.command(label, op, payload, quiet = true, onResult = onResult)
        }
        val canCommand = state.let { it is LinkState.Ready && !it.readOnly }
        if (showMap) {
            MapPickerScreen(tel, canCommand, busy, notice, run, onBack = { showMap = false; pickFrom = null },
                start = pickFrom)
            return
        }
        if (showLiveMap) {
            LiveMapScreen(tel, trail, journeys, stampLog, canPick = canCommand,
                onPick = { pickFrom = it; showMap = true }, onBack = { showLiveMap = false })
            return
        }
        val reviewed = review?.let { id -> journeys.find { it.id == id } }
        if (reviewed != null) {
            JourneyReviewScreen(reviewed, stampLog.filter { it.journeyId == reviewed.id },
                onBack = { review = null })
            return
        }
        if (showBattery) {
            BatteryGraphScreen(tel.name, batt, live, onBack = { showBattery = false })
            return
        }
        if (showBottle) {
            BottleGraphScreen(tel.name, tel.environment, env, live, onBack = { showBottle = false })
            return
        }
        TurtleHome(
            state = state, handshake = handshake, tel = tel, live = live, battHistory = batt,
            onBattery = { showBattery = true },
            envHistory = env,
            onBottle = { showBottle = true },
            tab = tab, onTab = { tab = it },
            bondState = bond, notice = notice, busy = busy, run = run, say = vm::say,
            onPickOnMap = { showMap = true },
            onServo = vm::servoTo,
            trail = trail,
            journeys = journeys,
            onOpenMap = { showLiveMap = true },
            onStartJourney = vm::startJourney,
            onEndJourney = vm::endJourney,
            onReviewJourney = { review = it },
            journeySetup = journeySetup,
            onJourneySetup = { journeySetup = it },
            stampLog = stampLog,
            onStamp = vm::stamp,
            onSetClock = vm::setTurtleClock,
            onSecureMode = vm::setSecureMode,
            powerTest = PowerTestUi(powerTest, powerTestUntil, onRun = vm::runPowerTest,
                onRead = { vm.readPowerTest() }),
            findWind = { stepX10, holdMs, timeoutMs, onResult ->
                vm.command(FIND_WIND, Op.SERVO_BENCH_SWEEP, Payloads.benchSettings(stepX10, holdMs),
                    progressTimeoutMs = timeoutMs, onResult = onResult)
            },
            onPair = vm::pair,
            onDisconnect = vm::disconnect,
            onForget = vm::forgetTurtle,
            settingsOpen = showSettings,
            onSettings = { showSettings = it },
            quietRun = quietRun,
        )
    }
}

@Composable
private fun Gate(title: String, body: String, button: String, onClick: () -> Unit) {
    Scaffold(
        topBar = { WranglerTopBar("Turtle Wrangler", null, false, onSettings = {}) },
        containerColor = Wrangler.Background,
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WCard {
                CardLabel(title)
                Muted(body)
            }
            GreenOutlineButton(button, onClick)
        }
    }
}
