package com.dele.ascend.ui

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dele.ascend.LauncherViewModel
import com.dele.ascend.SmartHome
import com.dele.ascend.home.HaAction
import com.dele.ascend.home.HaAddress
import com.dele.ascend.home.HaAuth
import com.dele.ascend.home.HaEntity
import com.dele.ascend.home.HaModel
import com.dele.ascend.home.HomeAssistant
import com.dele.ascend.home.HaLink.Status
import kotlinx.coroutines.launch

private const val HA_APP = "io.homeassistant.companion.android"

/** My Home over the whole screen, for the layouts without the Novrin menu. */
@Composable
fun MyHomeOverlay(vm: LauncherViewModel, glass: Boolean, onClose: () -> Unit) {
    var sockets by remember { mutableStateOf(false) }
    if (sockets) SmartHomeOverlay(glass) { sockets = false } else PageOverlay(glass, onClose) { MyHomePage(vm) { sockets = true } }
}

/** A section's page over the whole screen, with a way back. */
@Composable
fun PageOverlay(glass: Boolean, onClose: () -> Unit, page: @Composable () -> Unit) {
    androidx.activity.compose.BackHandler { onClose() }
    Box(Modifier.fillMaxSize().background(Sys.Bg).clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}) {
        if (glass) GlassWallpaper()
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            GlassButton("Back to home", Modifier.padding(start = 20.dp, top = 12.dp), onClick = onClose)
            page()
        }
    }
}

/** My Home: your rooms from Home Assistant, live. */
@Composable
fun MyHomePage(vm: LauncherViewModel, onSockets: () -> Unit) {
    val ha = HomeAssistant
    val ctx = LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) { SmartHome.init(ctx) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).pageSpace(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        when (ha.status) {
            Status.NOT_SET_UP -> HomeSetup(vm)
            Status.SIGN_IN -> { HomeSetup(vm, ha.address, ha.problem) }
            else -> ha.board.let { b -> if (b != null) BoardPage(b, vm, { HomeNotices() }) { HomeRooms(vm, plain = true); HomeFooter(vm, onSockets) } else HomeRooms(vm) }
        }
        // With a dashboard these sit under "All devices".
        if (ha.board == null || ha.status == Status.NOT_SET_UP || ha.status == Status.SIGN_IN) HomeFooter(vm, onSockets)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeFooter(vm: LauncherViewModel, onSockets: () -> Unit) {
    var leaving by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GlassButton(if (SmartHome.linked) "Sockets added to Novrin" else if (HomeAssistant.linked) "Add other sockets" else "Add sockets without Home Assistant", onClick = onSockets)
        if (HomeAssistant.linked) GlassButton("Disconnect Home Assistant") { leaving = true }
    }
    Spacer(Modifier.height(8.dp))
    if (leaving) AskDialog("Disconnect Home Assistant?", "Novrin forgets the address and your sign-in. Nothing in your home changes.", "Disconnect", { leaving = false }) {
        HomeAssistant.signOut(); vm.systemMessage = "Home Assistant is disconnected"
    }
}

// ── Rooms ────────────────────────────────────────────────────────

/** Sends an action. One with a question shows it first, and is only sent after a yes. */
@Composable
internal fun rememberRunner(): (HaAction) -> Unit {
    val ctx = LocalContext.current
    var asking by remember { mutableStateOf<HaAction?>(null) }
    fun send(a: HaAction, confirmed: Boolean) = HomeAssistant.run(a, confirmed) { problem ->
        if (problem != null) android.widget.Toast.makeText(ctx, problem, android.widget.Toast.LENGTH_LONG).show()
    }
    asking?.let { a -> AskDialog(a.question.orEmpty(), "", "Yes", { asking = null }) { send(a, confirmed = true) } }
    return { a -> if (a.question != null) asking = a else send(a, confirmed = false) }
}

@Composable
internal fun AskDialog(title: String, text: String, yes: String, onClose: () -> Unit, onYes: () -> Unit) {
    AlertDialog(onDismissRequest = onClose, containerColor = Sys.Popup, tonalElevation = 0.dp, shape = RoundedCornerShape(24.dp),
        title = { Text(title, color = Sys.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
        text = if (text.isBlank()) null else ({ Text(text, color = Sys.Dim, fontSize = 15.sp) }),
        confirmButton = { TextButton({ onClose(); onYes() }) { Text(yes, color = Sys.Cyan, fontSize = 16.sp, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClose) { Text("Cancel", color = Sys.Text, fontSize = 16.sp) } })
}

/** Why your home can't be reached just now, and what to do. */
@Composable
private fun HomeNotices() {
    val ha = HomeAssistant
    val rooms = ha.rooms
    if (ha.status == Status.UNREACHABLE) Column(Modifier.fillMaxWidth().glassPanel(RoundedCornerShape(18.dp), strong = true).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Can't reach your home", color = Color(0xFFFFC857), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(ha.problem + " Novrin keeps trying." + if (rooms.isNotEmpty()) " Below is how things were before." else "", color = Sys.Text, fontSize = 15.sp, lineHeight = 21.sp)
        GlassButton("Try again now", bright = true) { ha.retry() }
    }
    if (ha.status == Status.OTHER_NETWORK) Column(Modifier.fillMaxWidth().glassPanel(RoundedCornerShape(18.dp), strong = true).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (ha.onNetwork) "This isn't the network you signed in on" else "You are not on Wi-Fi", color = Color(0xFFFFC857), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text("To keep your sign-in safe, Novrin only connects to ${short(ha.address)} on your home network." +
            if (ha.onNetwork) " If you are at home and only your router changed, connect here." else " It connects by itself when you are back on it.",
            color = Sys.Text, fontSize = 15.sp, lineHeight = 21.sp)
        if (ha.onNetwork) GlassButton("I'm at home, connect") { ha.trustThisNetwork() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeRooms(vm: LauncherViewModel, plain: Boolean = false) {
    val ha = HomeAssistant
    val run = rememberRunner()
    var room by rememberSaveable { mutableStateOf("") }
    val rooms = ha.rooms
    val shown = rooms.filter { it.name == room }.ifEmpty { rooms }
    val lights = shown.flatMap { it.entities }.filter { it.startsWith("light.") && ha.entities[it]?.isOn == true }
    val on = rooms.sumOf { r -> r.entities.count { (it.startsWith("light.") || it.startsWith("switch.")) && ha.entities[it]?.isOn == true } }
    if (!plain) PageHeader(Section.MY_HOME, when (ha.status) {
        Status.LIVE -> if (rooms.isEmpty()) "Connected" else if (on == 0) "Everything is off" else if (on == 1) "1 thing is on" else "$on things are on"
        Status.CONNECTING -> "Connecting to your home…"
        else -> "Not connected"
    }) {
        if (ha.live && lights.isNotEmpty()) GoButton("moon", "Lights off") { lights.forEach { run(HaAction("light", "turn_off", it)) } }
    }
    if (!plain) HomeNotices()
    if (rooms.isEmpty()) {
        if (ha.live) Text("Home Assistant has no lights, switches or other devices to show yet.", color = Sys.Dim, fontSize = 15.sp)
        return
    }
    if (rooms.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("Everywhere", highlight = rooms.none { it.name == room }) { room = "" }
        rooms.forEach { r -> Chip(r.name, highlight = r.name == room) { room = r.name } }
    }
    if (ha.scenes.isNotEmpty() && rooms.none { it.name == room }) {
        Text("Scenes", color = Sys.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ha.scenes.mapNotNull { ha.entities[it] }.forEach { s ->
                GlassButton(s.name) { if (ha.live) HaModel.tap(s) { ha.entities[it] }?.let(run) else vm.systemMessage = "Home Assistant isn't connected right now." }
            }
        }
    }
    shown.forEach { r ->
        val unsorted = rooms.size == 1 && r.name == HaModel.OTHER_ROOM
        Text(if (unsorted) "Your devices" else r.name, color = Sys.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        if (unsorted) Text("To see rooms here, give each device an area in the Home Assistant app.", color = Sys.Dim, fontSize = 14.sp)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cols = (maxWidth.value / 236f).toInt().coerceIn(1, 5)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                r.entities.chunked(cols).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { id -> Box(Modifier.weight(1f)) { ha.entities[id]?.let { DeviceCard(it, ha.live, run) } } }
                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

private fun look(e: HaEntity): Triple<String, Palette, EmblemBody> = when (e.domain) {
    "light" -> Triple("lamp", Palette.ORANGE, EmblemBody.CIRCLE)
    "switch", "input_boolean" -> Triple("plug", Palette.VIOLET, EmblemBody.SQUARE)
    "climate" -> Triple("thermo", Palette.PINK, EmblemBody.DROP)
    "lock", "alarm_control_panel" -> Triple(if (e.domain == "lock") "lock" else "shield", Palette.INDIGO, EmblemBody.SQUARE)
    "cover" -> Triple(if (e.kind == "garage" || e.kind == "door" || e.kind == "gate") "door" else "blinds", Palette.TEAL, EmblemBody.FOLDED)
    "camera" -> Triple("eye", Palette.INDIGO, EmblemBody.CIRCLE)
    "fan" -> Triple("wind", Palette.BLUE, EmblemBody.CIRCLE)
    "media_player" -> Triple("sound", Palette.MAGENTA, EmblemBody.SQUARE)
    "script", "button" -> Triple("play", Palette.GREEN, EmblemBody.CIRCLE)
    "binary_sensor" -> Triple(when (e.kind) { "door", "garage_door", "opening", "window" -> "door"; "motion", "occupancy", "presence" -> "eye"; "moisture" -> "drop"; else -> "bell" }, Palette.TEAL, EmblemBody.CIRCLE)
    else -> Triple(when (e.kind) { "temperature" -> "thermo"; "humidity", "water" -> "drop"; "power" -> "bolt"; "illuminance" -> "sun"; else -> "wind" }, Palette.BLUE, EmblemBody.DROP)
}

@Composable
internal fun DeviceCard(e: HaEntity, live: Boolean, run: (HaAction) -> Unit) {
    val ctx = LocalContext.current
    val tap = if (live) HaModel.tap(e) else null
    val (icon, palette, body) = look(e)
    var watching by remember { mutableStateOf(false) }
    if (watching) CameraFull(e.id) { watching = false }
    val switchable = e.domain in setOf("light", "switch", "input_boolean", "fan")
    Column(Modifier.fillMaxWidth().heightIn(min = 84.dp).glassPanel(RoundedCornerShape(18.dp), strong = e.isOn && switchable)
        .then(if (tap != null) Modifier.clickable(role = if (switchable) Role.Switch else Role.Button) { run(tap) } else if (live && e.domain == "camera") Modifier.clickable(role = Role.Button) { watching = true } else Modifier).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // An emblem glows in colour when the thing is on, and is plain glass when it is off.
            if (switchable && !e.isOn) Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(Sys.Text.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
                AIcon(icon, Sys.Text.copy(alpha = 0.7f), 22.dp)
            } else Emblem(icon, palette, body, 44.dp)
            Column(Modifier.weight(1f)) {
                Text(e.name, color = Sys.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, lineHeight = 18.sp, overflow = TextOverflow.Ellipsis)
                Text(HaModel.describe(e), color = Sys.Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!live || !e.available) return@Column
        when (e.domain) {
            "light" -> if (e.isOn && HaModel.canDim(e)) DimSlider(e, run)
            "climate" -> Thermostat(e, run)
            "cover" -> if (e.state == "opening" || e.state == "closing") GlassButton("Stop") { run(HaModel.stopCover(e)) }
            "alarm_control_panel" -> if (HaModel.alarmNeedsCode(e)) GlassButton("Open Home Assistant") { openPackage(ctx, HA_APP) }
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (e.state == "disarmed") { Chip("Home") { run(HaModel.alarm(e, "alarm_arm_home")) }; Chip("Away") { run(HaModel.alarm(e, "alarm_arm_away")) } }
                    else Chip("Turn off") { run(HaModel.alarm(e, "alarm_disarm")) }
                }
        }
    }
}

@Composable
internal fun DimSlider(e: HaEntity, run: (HaAction) -> Unit) {
    val now = HaModel.brightness(e)
    var drag by remember(now) { mutableFloatStateOf(now.toFloat()) }
    Slider(drag, { drag = it }, valueRange = 1f..100f, onValueChangeFinished = { run(HaModel.dim(e, drag.toInt())) },
        modifier = Modifier.fillMaxWidth().height(28.dp).semantics { contentDescription = "Brightness of ${e.name}" },
        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Palette.ORANGE.bright, inactiveTrackColor = Sys.Text.copy(alpha = 0.18f)))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Thermostat(e: HaEntity, run: (HaAction) -> Unit) {
    val target = e.number("temperature")
    if (target != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RoundStep("minus", "Cooler", HaModel.warmer(e, -1), run)
        Text("${HaModel.number(target)}°", color = Sys.Text, fontSize = 26.sp, fontWeight = FontWeight.Light)
        RoundStep("plus", "Warmer", HaModel.warmer(e, 1), run)
    }
    val modes = e.list("hvac_modes")
    if (modes.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        modes.forEach { m -> Chip(m.replace('_', ' ').replaceFirstChar { it.uppercase() }, highlight = m == e.state) { run(HaModel.climateMode(e, m)) } }
    }
}

@Composable
private fun RoundStep(icon: String, label: String, action: HaAction?, run: (HaAction) -> Unit) {
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).background(Sys.Text.copy(alpha = if (action == null) 0.06f else 0.16f))
        .clickable(enabled = action != null, role = Role.Button) { action?.let(run) }.semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        AIcon(icon, Sys.Text.copy(alpha = if (action == null) 0.4f else 1f), 20.dp)
    }
}

/** The home card asks the same question as your dashboard does, such as before switching a heater. */
private fun quickTap(e: HaEntity): HaAction? {
    val own = HomeAssistant.board?.cardOf(e.id)?.let { com.dele.ascend.home.HaBoard.tap(it, "tap_action", HomeAssistant.board) { id -> HomeAssistant.entities[id] } }
    return (own as? com.dele.ascend.home.HaTap.Run)?.action ?: HaModel.tap(e)
}

/** A few lights and switches for the home card and standby. */
@Composable
fun HomeQuickList(onOpen: (() -> Unit)?) {
    val ha = HomeAssistant
    val run = rememberRunner()
    when (ha.status) {
        Status.SIGN_IN -> Text("Home Assistant needs you to sign in again.", color = Sys.Text, fontSize = 14.sp)
        Status.UNREACHABLE -> Text("Can't reach your home right now.", color = Sys.Text, fontSize = 14.sp)
        Status.OTHER_NETWORK -> Text("You are away from your home network.", color = Sys.Text, fontSize = 14.sp)
        Status.CONNECTING -> Text("Connecting…", color = Sys.Dim, fontSize = 14.sp)
        else -> {
            val all = ha.rooms.flatMap { it.entities }.mapNotNull { ha.entities[it] }
            val list = all.filter { it.domain == "light" || it.domain == "switch" }.filter { it.available }
            val warm = all.firstOrNull { it.domain == "climate" && it.number("current_temperature") != null }
            Text(listOfNotNull("${list.count { it.isOn }} on", warm?.number("current_temperature")?.let { "${HaModel.number(it)}° inside" }).joinToString(" · "), color = Sys.Dim, fontSize = 13.sp)
            // The order stays put while you tap, so the next tap never lands on something else.
            val mine = ha.board?.entities?.toList().orEmpty()
            list.sortedBy { e -> mine.indexOf(e.id).let { if (it < 0) Int.MAX_VALUE else it } }.take(4).forEach { e ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Switch) { quickTap(e)?.let(run) }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(ha.board?.cardOf(e.id)?.name ?: e.name, color = Sys.Text, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (e.isOn) "On" else "Off", color = if (e.isOn) Sys.Bg else Sys.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (e.isOn) Sys.Cyan else Sys.Text.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 5.dp))
                }
            }
            if (list.isEmpty()) Text("No lights or switches yet.", color = Sys.Dim, fontSize = 14.sp)
        }
    }
    if (onOpen != null) Text("All rooms ›", color = Sys.Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onOpen() }.padding(4.dp))
}

/** The address without http://, but only when it still means the same when read back. */
private fun short(base: String) = base.removePrefix("http://").takeIf { (HaAddress.parse(it) as? HaAddress.Ok)?.base == base } ?: base

// ── Setting up ───────────────────────────────────────────────────

@Composable
private fun HomeSetup(vm: LauncherViewModel, known: String = "", problem: String = "") {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var address by rememberSaveable { mutableStateOf(short(known)) }
    var note by remember { mutableStateOf(problem) }
    var useToken by rememberSaveable { mutableStateOf(false) }
    var token by remember { mutableStateOf("") } // never saved with the screen
    var signingIn by remember { mutableStateOf<HaAuth.Attempt?>(null) }
    var busy by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { val stop = HomeAssistant.look(ctx); onDispose { stop() } }

    fun connect() {
        when (val r = HaAddress.parse(address)) {
            is HaAddress.Bad -> note = r.message
            is HaAddress.Ok -> {
                note = ""
                if (!useToken) signingIn = HomeAssistant.attempt(r.base)
                else if (token.isBlank()) note = "Paste the token you made in Home Assistant."
                else { busy = true; scope.launch { val t = token; token = ""; HomeAssistant.useToken(r.base, t); busy = false } }
            }
        }
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Emblem(Section.MY_HOME, if (Sys.compact) 120.dp else 168.dp)
        Text(if (known.isEmpty()) "Your home, in one place" else "Sign in again", color = Sys.Text, fontSize = if (Sys.compact) 30.sp else 40.sp, fontWeight = FontWeight.Light,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text("Connect Home Assistant to see your rooms, lights and heating here.", color = Sys.Dim, fontSize = 17.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        val card = if (Sys.compact) Modifier.fillMaxWidth() else Modifier.fillMaxWidth(0.72f)
        Column(card.glassPanel(RoundedCornerShape(18.dp)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            HomeAssistant.found.forEach { base ->
                val chosen = (HaAddress.parse(address) as? HaAddress.Ok)?.base == base
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Sys.Text.copy(alpha = if (chosen) 0.18f else 0.08f))
                    .clickable(role = Role.Button) { address = short(base); note = "" }.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AIcon(if (chosen) "check" else "wifi", Sys.Cyan, 22.dp)
                    Column(Modifier.weight(1f)) {
                        Text("Found on your Wi-Fi", color = Sys.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(base.substringAfter("://"), color = Sys.Dim, fontSize = 13.sp)
                    }
                }
            }
            Field("Address, for example homeassistant.local", address, { address = it; note = "" }, KeyboardType.Uri, onGo = ::connect)
            if (useToken) {
                Field("Long-lived access token", token, { token = it; note = "" }, KeyboardType.Password, secret = true, onGo = ::connect)
                Text("Make one in Home Assistant: your profile, then Security, then Long-lived access tokens.", color = Sys.Dim, fontSize = 13.sp, lineHeight = 18.sp)
            }
            Text(if (useToken) "Sign in with my name and password instead" else "Use an access token instead", color = Sys.Cyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { useToken = !useToken; token = ""; note = "" }.padding(vertical = 8.dp, horizontal = 2.dp))
            if (note.isNotBlank()) Text(note, color = Color(0xFFFFC857), fontSize = 14.sp, lineHeight = 19.sp)
        }
        GoButton("home", if (busy) "Wait…" else "Connect", 96.dp, enabled = !busy) { connect() }
        Text("Your sign-in is kept encrypted on this device only.", color = Sys.Dim, fontSize = 13.sp)
    }
    signingIn?.let { attempt ->
        SignInWindow(attempt, onClose = { signingIn = null }, onCode = { code ->
            signingIn = null; busy = true
            scope.launch {
                val wrong = HomeAssistant.finish(attempt, code)
                busy = false; note = wrong.orEmpty()
                if (wrong == null) vm.systemMessage = "Home Assistant is connected"
            }
        }, onProblem = { signingIn = null; note = it })
    }
}

@Composable
internal fun Field(hint: String, value: String, onChange: (String) -> Unit, type: KeyboardType, secret: Boolean = false, onGo: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.fillMaxWidth().clip(shape).background(Color.Black.copy(alpha = if (Sys.theme.light) 0.05f else 0.22f)).border(1.dp, Sys.Text.copy(alpha = 0.16f), shape).padding(horizontal = 14.dp, vertical = 14.dp)) {
        if (value.isEmpty()) Text(hint, color = Sys.Dim, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(color = Sys.Text, fontSize = 16.sp), cursorBrush = SolidColor(Sys.Cyan),
            keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { onGo() }),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = hint })
    }
}

/** Home Assistant's own login page. Novrin never sees your password, only the one-time code at the end. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SignInWindow(attempt: HaAuth.Attempt, onClose: () -> Unit, onCode: (String) -> Unit, onProblem: (String) -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Sys.Popup).systemBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Sign in to Home Assistant", color = Sys.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(attempt.base, color = Sys.Dim, fontSize = 13.sp)
                }
                GlassButton("Cancel", onClick = onClose)
            }
            var done by remember { mutableStateOf(false) }
            AndroidView(modifier = Modifier.fillMaxSize(), factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        fun answered(url: String): Boolean {
                            if (!attempt.isAnswer(url)) return false
                            if (!done) {
                                done = true
                                val code = attempt.code(url)
                                if (code != null) onCode(code) else onProblem("The sign-in wasn't finished. Please try again.")
                            }
                            return true
                        }
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            val url = request.url.toString()
                            return request.isForMainFrame && (answered(url) || !attempt.allows(url))
                        }
                        override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) { if (answered(url)) view.stopLoading() }
                        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                            if (request.isForMainFrame && !done) { done = true; onProblem("Can't reach Home Assistant at ${attempt.base.substringAfter("://")}. Is it on, and are you on your home Wi-Fi?") }
                        }
                    }
                    loadUrl(attempt.url)
                }
            }, onRelease = { web ->
                // Leave nothing of the login page behind. Only this address: the toolkit pages keep their notes.
                WebStorage.getInstance().deleteOrigin(attempt.base)
                web.clearHistory(); web.destroy()
            })
        }
    }
}
