package com.dele.ascend.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.dele.ascend.LauncherViewModel
import com.dele.ascend.home.HaAction
import com.dele.ascend.home.HaBoard
import com.dele.ascend.home.HaCard
import com.dele.ascend.home.HaEntity
import com.dele.ascend.home.HaModel
import com.dele.ascend.home.HaTap
import com.dele.ascend.home.HaView
import com.dele.ascend.home.HomeAssistant
import com.dele.ascend.home.objects
import com.dele.ascend.home.text
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

val RoundCard = RoundedCornerShape(16.dp)
private const val ALL = "novrin:all"

/** What the cards on a page need from the page. */
private class Desk(val run: (HaAction) -> Unit, val go: (String) -> Unit, val info: (HaCard) -> Unit, val camera: (HaEntity) -> Unit, val now: Long, val cameraOpen: String?)
private val LocalDesk = compositionLocalOf<Desk> { error("only on a dashboard page") }

fun Modifier.tapTo(label: String, onClick: () -> Unit): Modifier = clickable(onClickLabel = label, role = Role.Button, onClick = onClick).semantics { contentDescription = label }

private val find: (String) -> HaEntity? = { HomeAssistant.entities[it] }

/** Does what the card says. Only for cards that run something. */
fun tapCard(c: HaCard, key: String, run: (HaAction) -> Unit) { (HaBoard.tap(c, key, HomeAssistant.board, find) as? HaTap.Run)?.let { run(it.action) } }

private fun Desk.tap(c: HaCard, key: String) = when (val t = HaBoard.tap(c, key, HomeAssistant.board, find)) {
    is HaTap.Run -> run(t.action)
    is HaTap.Go -> go(t.view)
    HaTap.Info -> info(c)
    HaTap.None -> Unit
}

/** My Home, drawn from your own Home Assistant dashboard. [everything] shows all devices by room. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BoardPage(board: HaBoard, vm: LauncherViewModel, notices: @Composable () -> Unit, everything: @Composable () -> Unit) {
    val run = rememberRunner()
    var at by rememberSaveable { mutableStateOf("") }
    var info by remember { mutableStateOf<HaCard?>(null) }
    var camera by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(20_000); value = System.currentTimeMillis() } }
    val view = if (at == ALL) null else board.views.firstOrNull { it.path == at } ?: board.views.first()
    val desk = Desk(run, { at = it }, { info = it }, { camera = it.id }, now, camera)
    CompositionLocalProvider(LocalDesk provides desk) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (!Sys.compact) Emblem(Section.MY_HOME, 76.dp)
            Box(Modifier.weight(1f)) {
                val text = view?.header?.json?.text("content")
                if (text != null) Markdown(text, view.header.json, 34.sp) else Text(view?.title ?: "All devices", color = Sys.Text, fontSize = 36.sp, fontWeight = FontWeight.Light)
            }
            if (HomeAssistant.live) GoButton("plus", "Add", if (Sys.compact) 56.dp else 66.dp) { adding = true }
        }
        notices()
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            board.views.forEach { v -> PageTab(v.title, v.icon ?: "view-dashboard", v == view) { at = v.path } }
            PageTab("All devices", "devices", view == null) { at = ALL }
        }
        if (view == null) everything() else {
            val badges = view.badges.filter { it.visible(find) }
            if (badges.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { badges.forEach { Badge(it) } }
            Sections(view)
        }
    }
    camera?.let { CameraFull(it) { camera = null } }
    info?.let { c -> InfoWindow(c, vm) { info = null } }
    if (adding) AddWindow(board, view, vm) { adding = false }
}

@Composable
private fun PageTab(title: String, icon: String, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.clip(shape).background(Sys.Text.copy(alpha = if (on) 0.24f else 0.08f)).border(1.dp, Sys.Text.copy(alpha = if (on) 0.34f else 0.10f), shape)
        .selectable(selected = on, role = Role.Tab, onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MdiIcon(icon, Sys.Text, 20.dp)
        Text(title, color = Sys.Text, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun Sections(view: HaView) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val cols = ((maxWidth.value + 18f) / 318f).toInt().coerceIn(1, view.maxColumns)
    val shown = view.sections.map { s -> s to s.cards.filter { it.visible(find) } }.filter { it.second.isNotEmpty() }
    Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
        HaBoard.rows(shown.map { it.first.span }, cols).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                row.forEach { i ->
                    val span = shown[i].first.span.coerceAtMost(cols)
                    Column(Modifier.weight(span.toFloat()), verticalArrangement = Arrangement.spacedBy(8.dp)) { Cards(shown[i].second, 12 * span) }
                }
                val left = cols - row.sumOf { shown[it].first.span.coerceAtMost(cols) }
                if (left > 0) Spacer(Modifier.weight(left.toFloat()))
            }
        }
    }
}

@Composable
private fun Cards(cards: List<HaCard>, total: Int) {
    HaBoard.lines(cards, total) { it.columns(total) }.forEach { line ->
        val even = line.size > 1 && line.all { it.type == "tile" || it.type == "button" }
        if (even) EvenLine(line.map { it.columns(total) }, total) { line.forEach { c -> Box(propagateMinConstraints = true) { BoardCard(c) } } }
        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            line.forEach { c -> Box(Modifier.weight(c.columns(total).toFloat()), propagateMinConstraints = true) { BoardCard(c) } }
            val left = total - line.sumOf { it.columns(total) }
            if (left > 0) Spacer(Modifier.weight(left.toFloat()))
        }
    }
}

/** Cards side by side, all as tall as the tallest. The height is only a minimum, so words are never cut off. */
@Composable
private fun EvenLine(columns: List<Int>, total: Int, content: @Composable () -> Unit) = Layout(content, Modifier.fillMaxWidth()) { cards, limits ->
    val gap = 8.dp.roundToPx()
    // As wide as the same cards would be in a full line, so that every line on the page lines up.
    val left = total - columns.sum()
    val room = (limits.maxWidth - gap * (cards.size - 1 + if (left > 0) 1 else 0)).coerceAtLeast(0)
    val widths = columns.map { room * it / total }
    val tall = cards.indices.maxOf { cards[it].minIntrinsicHeight(widths[it]) }
    val placed = cards.mapIndexed { i, c -> c.measure(Constraints(minWidth = widths[i], maxWidth = widths[i], minHeight = tall)) }
    layout(limits.maxWidth, placed.maxOf { it.height }) {
        var x = 0
        placed.forEach { it.placeRelative(x, 0); x += it.width + gap }
    }
}

@Composable
private fun BoardCard(c: HaCard) {
    val e = c.entity?.let(find)
    when (c.type) {
        "heading" -> Heading(c)
        "tile", "entity", "sensor", "light", "thermostat", "humidifier", "alarm-panel" -> Tile(c, e)
        "button" -> ButtonCard(c, e)
        "gauge" -> GaugeCard(c)
        "history-graph", "statistics-graph" -> HistoryCard(c)
        "logbook" -> ActivityCard(c)
        "weather-forecast" -> WeatherCard(c, e)
        "picture-entity", "picture-glance" -> {
            val cam = c.json.text("camera_image")?.let(find) ?: e
            if (cam == null || cam.domain == "camera") CameraCard(c, cam, cam != null && LocalDesk.current.cameraOpen == cam.id, LocalDesk.current.camera) else Tile(c, e)
        }
        "entities", "glance" -> EntitiesCard(c)
        "media-control" -> Tile(HaCard(JSONObject(c.json.toString()).put("features", org.json.JSONArray("""[{"type":"media-player-volume-slider"},{"type":"media-player-playback"}]""")), origin = c.origin), e)
        "markdown" -> Column(if (c.json.optBoolean("text_only")) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().glassPanel(RoundCard).padding(16.dp)) { Markdown(c.json.optString("content"), c.json, 24.sp) }
        else -> Text("This card (${c.type}) only shows in Home Assistant.", color = Sys.Dim, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().glassPanel(RoundCard).padding(14.dp))
    }
}

@Composable
fun Missing(c: HaCard) = Text("${c.name ?: c.entity ?: "This device"} isn't in Home Assistant any more.", color = Sys.Dim, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().glassPanel(RoundCard).padding(14.dp))

@Composable
private fun Heading(c: HaCard) {
    val desk = LocalDesk.current
    val goes = HaBoard.tap(c, "tap_action", HomeAssistant.board, find) !is HaTap.None
    Row(Modifier.fillMaxWidth().heightIn(min = 34.dp).clip(RoundedCornerShape(10.dp)).then(if (goes) Modifier.clickable(role = Role.Button) { desk.tap(c, "tap_action") } else Modifier).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        c.icon?.let { MdiIcon(it, Sys.Text, 21.dp) }
        Text(c.json.optString("heading"), color = Sys.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (goes) MdiIcon("chevron-right", Sys.Dim, 20.dp)
        Spacer(Modifier.weight(1f))
        c.json.optJSONArray("badges").objects().map { HaCard(it) }.filter { it.visible(find) }.forEach { b ->
            val e = b.entity?.let(find) ?: return@forEach
            MdiIcon(b.icon ?: Mdi.of(e), tint(b, e), 17.dp)
            Text(HaModel.describe(e), color = Sys.Dim, fontSize = 13.sp, maxLines = 1)
        }
    }
}

/** Coloured while it is on, or when it only measures something. */
private fun lit(e: HaEntity) = e.available && e.state != "unknown" && (e.isOn || e.domain in setOf("sensor", "weather", "camera") || (e.domain == "media_player" && e.state !in setOf("off", "standby", "idle")))

@Composable
private fun tint(c: HaCard, e: HaEntity): Color = if (!lit(e)) Sys.Text.copy(alpha = 0.62f) else haColor(c.color, when (e.domain) {
    "light", "switch", "input_boolean", "fan" -> Color(0xFFFFCB33); "climate" -> Color(0xFFFF8A5C); "lock", "binary_sensor" -> Color(0xFFFF6B60); else -> Color(0xFF6DB6FF)
})

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Tile(c: HaCard, e: HaEntity?) {
    if (e == null) { Missing(c); return }
    val desk = LocalDesk.current
    val color = tint(c, e)
    val name = c.name ?: e.name
    val words = HaBoard.words(c, e, desk.now)
    Column(Modifier.fillMaxWidth().heightIn(min = 66.dp).glassPanel(RoundCard, strong = e.isOn)
        .combinedClickable(role = if (e.domain in setOf("switch", "light", "fan", "input_boolean")) Role.Switch else Role.Button, onLongClickLabel = "Details", onLongClick = { desk.info(c) }) { desk.tap(c, "tap_action") }
        .padding(horizontal = 9.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterVertically)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(color.copy(alpha = if (lit(e)) 0.24f else 0.12f)).combinedClickable(onLongClick = { desk.info(c) }) { desk.tap(c, "icon_tap_action") }, contentAlignment = Alignment.Center) {
                MdiIcon(c.icon ?: Mdi.of(e), color, 21.dp)
            }
            Column(Modifier.weight(1f)) {
                Text(name, color = Sys.Text, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(words, color = Sys.Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        c.features.forEach { f ->
            when (f.optString("type")) {
                "trend-graph" -> TrendLine(e.id, f.optDouble("hours_to_show", 24.0).takeIf { it.isFinite() && it > 0 } ?: 24.0, color)
                "media-player-playback" -> Playback(e)
                "media-player-volume-slider" -> if (e.number("volume_level") != null) Volume(e)
                "light-brightness" -> if (e.isOn && HaModel.canDim(e)) DimSlider(e, desk.run)
            }
        }
        if (c.type == "thermostat" && e.available) Thermostat(e, desk.run)
    }
}

@Composable
private fun Playback(e: HaEntity) {
    val desk = LocalDesk.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        HaBoard.playback(e).forEach { (icon, label, action) ->
            Box(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(12.dp)).background(Sys.Text.copy(alpha = if (action == null) 0.05f else 0.14f))
                .clickable(enabled = action != null, role = Role.Button) { action?.let(desk.run) }.semantics { contentDescription = "$label, ${e.name}" }, contentAlignment = Alignment.Center) {
                MdiIcon(icon, Sys.Text.copy(alpha = if (action == null) 0.35f else 1f), 24.dp)
            }
        }
    }
}

@Composable
private fun Volume(e: HaEntity) {
    val desk = LocalDesk.current
    val now = e.number("volume_level")?.toFloat() ?: 0f
    var drag by remember(now) { mutableFloatStateOf(now) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MdiIcon("volume-high", Sys.Dim, 20.dp)
        Slider(drag, { drag = it }, onValueChangeFinished = { desk.run(HaBoard.volume(e, drag)) }, modifier = Modifier.weight(1f).height(30.dp).semantics { contentDescription = "Volume of ${e.name}" },
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color(0xFF6DB6FF), inactiveTrackColor = Sys.Text.copy(alpha = 0.18f)))
    }
}

@Composable
private fun ButtonCard(c: HaCard, e: HaEntity?) {
    val desk = LocalDesk.current
    val color = if (e != null) tint(c, e) else haColor(c.color, Sys.Cyan)
    Column(Modifier.fillMaxWidth().heightIn(min = 104.dp).glassPanel(RoundCard).clickable(role = Role.Button) {
        // A button without instructions switches its device, as in Home Assistant.
        if (c.json.has("tap_action") || e == null) desk.tap(c, "tap_action") else desk.tap(c, "icon_tap_action")
    }.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
        MdiIcon(c.icon ?: Mdi.of(e), color, 40.dp)
        val name = c.name ?: e?.name
        if (name != null) Text(name, color = Sys.Text, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (c.json.optBoolean("show_state") && e != null) Text(HaModel.describe(e), color = Sys.Dim, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
private fun Badge(c: HaCard) {
    val e = c.entity?.let(find) ?: return
    val desk = LocalDesk.current
    val shape = RoundedCornerShape(20.dp)
    val state = c.json.optBoolean("show_state", true)
    val name = if (c.json.optBoolean("show_name") || !state) c.name ?: e.name else null
    Row(Modifier.heightIn(min = 40.dp).glassPanel(shape).clickable(role = Role.Button) { desk.tap(c, "tap_action") }.padding(horizontal = 14.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        MdiIcon(c.icon ?: Mdi.of(e), tint(c, e), 20.dp)
        Column {
            if (name != null) Text(name, color = if (state) Sys.Dim else Sys.Text, fontSize = if (state) 11.sp else 14.sp, lineHeight = 14.sp)
            if (state) Text(HaBoard.words(c, e, desk.now), color = Sys.Text, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun EntitiesCard(c: HaCard) {
    val desk = LocalDesk.current
    Column(Modifier.fillMaxWidth().glassPanel(RoundCard).padding(horizontal = 16.dp, vertical = 12.dp)) {
        c.json.text("title")?.let { Text(it, color = Sys.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 6.dp)) }
        val rows = c.json.optJSONArray("entities")
        for (i in 0 until (rows?.length() ?: 0)) {
            val o = rows!!.optJSONObject(i) ?: JSONObject().put("entity", rows.optString(i))
            if (o.optString("type") == "section") { Text(o.optString("label"), color = Sys.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)); continue }
            if (o.optString("type") == "divider") { Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(1.dp).background(Sys.Text.copy(alpha = 0.14f))); continue }
            val row = HaCard(o); val e = row.entity?.let(find) ?: continue
            val switch = if (e.domain in setOf("light", "switch", "fan", "input_boolean")) HaModel.tap(e, find)?.let { HaBoard.guard(it, HomeAssistant.board, find, row) } else null
            Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).clip(RoundedCornerShape(10.dp)).clickable(role = if (switch != null) Role.Switch else Role.Button) { if (switch != null) desk.run(switch) else desk.info(row) }.padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                MdiIcon(row.icon ?: Mdi.of(e), tint(row, e), 21.dp)
                Text(row.name ?: e.name, color = Sys.Text, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(HaModel.describe(e), color = Sys.Text, fontSize = 14.sp, maxLines = 1)
            }
        }
    }
}

private val CLOCK = DateTimeFormatter.ofPattern("HH:mm")
private val LONG_DAY = DateTimeFormatter.ofPattern("EEEE d MMMM")

/** What happened lately, newest first. */
@Composable
private fun ActivityCard(c: HaCard) {
    val target = c.json.optJSONObject("target")?.opt("entity_id")
    val ids = remember(c) { (if (target is org.json.JSONArray) (0 until target.length()).map { target.optString(it) } else listOfNotNull(target as? String)).ifEmpty { c.entities() } }
    val hours = c.json.optDouble("hours_to_show", 24.0).takeIf { it.isFinite() && it > 0 } ?: 24.0
    val newest = ids.maxOfOrNull { find(it)?.changed ?: 0L } ?: 0L
    val list by produceState<List<HomeAssistant.Moment>?>(null, ids, hours, newest, HomeAssistant.session) { delay(if (value == null) 0 else 700); HomeAssistant.activity(ids, hours)?.let { value = it } }
    var show by remember { mutableIntStateOf(6) }
    val names = HomeAssistant.board
    Column(Modifier.fillMaxWidth().glassPanel(RoundCard).padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val all = list
        if (all == null || all.isEmpty()) Text(if (all == null) "Loading…" else "Nothing happened in the last ${HaModel.number(hours)} hours.", color = Sys.Dim, fontSize = 14.sp)
        var day: LocalDate? = null
        all.orEmpty().take(show).forEach { m ->
            val t = Instant.ofEpochMilli(m.at).atZone(ZoneId.systemDefault())
            if (t.toLocalDate() != day) {
                day = t.toLocalDate()
                Text((if (day == LocalDate.now()) "Today · " else if (day == LocalDate.now().minusDays(1)) "Yesterday · " else "") + t.format(LONG_DAY), color = Sys.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 6.dp))
            }
            val e = find(m.id)
            val then = e?.copy(state = m.state) ?: HaEntity(m.id, m.state, JSONObject())
            Row(Modifier.fillMaxWidth().heightIn(min = 38.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(if (then.isOn) Color(0xFFFFCB33) else Sys.Text.copy(alpha = 0.4f)))
                Text(names?.cardOf(m.id)?.name ?: then.name, color = Sys.Text, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(HaModel.describe(then), color = Sys.Text, fontSize = 14.sp)
                Text(t.format(CLOCK), color = Sys.Dim, fontSize = 13.sp)
            }
        }
        if ((all?.size ?: 0) > show) Text("Show more", color = Sys.Cyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { show += 20 }.padding(8.dp))
    }
}

private fun sky(state: String) = when (state) { "sunny" -> Color(0xFFFFD84D); "clear-night" -> Color(0xFFFFF0A8); "rainy", "pouring", "lightning-rainy", "snowy-rainy", "hail" -> Color(0xFF8CC8FF); "lightning" -> Color(0xFFFFCB33); else -> Color(0xFFDDE3EE) }

@Composable
private fun WeatherCard(c: HaCard, e: HaEntity?) {
    if (e == null) { Missing(c); return }
    val kind = c.json.text("forecast_type") ?: "daily"
    var days by remember(e.id, kind) { mutableStateOf<List<JSONObject>>(emptyList()) }
    if (c.json.optBoolean("show_forecast", true)) DisposableEffect(e.id, kind, HomeAssistant.session) {
        val stop = HomeAssistant.subscribe(JSONObject().put("type", "weather/subscribe_forecast").put("forecast_type", kind).put("entity_id", e.id)) { days = it.optJSONArray("forecast").objects() }
        onDispose { stop() }
    }
    fun deg(v: Double?) = v?.let { "${HaModel.number(it)}°" } ?: "–"
    Column(Modifier.fillMaxWidth().glassPanel(RoundCard).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            MdiIcon(Mdi.weather(e.state), sky(e.state), 46.dp)
            Column(Modifier.weight(1f)) {
                Text(HaModel.describe(e), color = Sys.Text, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(c.name ?: e.name, color = Sys.Dim, fontSize = 13.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${e.number("temperature")?.let { HaModel.number(it) } ?: "–"} ${e.text("temperature_unit") ?: "°"}", color = Sys.Text, fontSize = 20.sp)
                days.firstOrNull()?.let { d -> Text("${deg(d.optDouble("temperature").takeIf { it.isFinite() })} / ${deg(d.optDouble("templow").takeIf { it.isFinite() })}", color = Sys.Dim, fontSize = 13.sp) }
            }
        }
        if (days.isNotEmpty()) Row(Modifier.fillMaxWidth()) {
            days.take(5).forEach { d ->
                val t = runCatching { OffsetDateTime.parse(d.optString("datetime")).atZoneSameInstant(ZoneId.systemDefault()) }.getOrNull()
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(t?.format(DateTimeFormatter.ofPattern(if (kind == "hourly") "HH:mm" else "EEE")).orEmpty(), color = Sys.Dim, fontSize = 13.sp)
                    MdiIcon(Mdi.weather(d.optString("condition")), sky(d.optString("condition")), 30.dp)
                    Text(deg(d.optDouble("temperature").takeIf { it.isFinite() }), color = Sys.Text, fontSize = 14.sp)
                    Text(d.optDouble("templow").takeIf { it.isFinite() }?.let { deg(it) }.orEmpty(), color = Sys.Dim, fontSize = 13.sp)
                }
            }
        }
    }
}

/** Your own text. Home Assistant fills in the live values and sends it again when they change. */
@Composable
private fun Markdown(text: String, card: JSONObject, title: androidx.compose.ui.unit.TextUnit) {
    val live = HaBoard.isTemplate(text)
    var shown by remember(text) { mutableStateOf(if (live) "" else text) }
    if (live) DisposableEffect(text, HomeAssistant.session) {
        val stop = HomeAssistant.subscribe(JSONObject().put("type", "render_template").put("template", text).put("variables", JSONObject().put("config", card))) { r -> if (r.has("result")) shown = r.optString("result") }
        onDispose { stop() }
    }
    val bright = Sys.Text
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        shown.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            val level = line.takeWhile { it == '#' }.length
            val words = buildAnnotatedString {
                line.drop(level).trim().removePrefix("- ").split("**").forEachIndexed { i, part -> if (i % 2 == 1) withStyle(SpanStyle(color = bright, fontWeight = FontWeight.SemiBold)) { append(part) } else append(part) }
            }
            if (level > 0) Text(words, color = Sys.Text, fontSize = if (level == 1) title else 20.sp, lineHeight = if (level == 1) title * 1.15f else 24.sp, fontWeight = FontWeight.Light)
            else Text(words, color = Sys.Dim, fontSize = 15.sp, lineHeight = 21.sp)
        }
    }
}

@Composable
fun RoundMdi(icon: String, label: String, size: Dp, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape).tapTo(label, onClick), contentAlignment = Alignment.Center) { MdiIcon(icon, Color.White, size * 0.5f) }
}

/** Everything about one device: its controls, its course over the day, and taking it off the page. */
@Composable
private fun InfoWindow(c: HaCard, vm: LauncherViewModel, onClose: () -> Unit) {
    val e = c.entity?.let(find)
    val ask = rememberRunner()
    val run: (HaAction) -> Unit = { ask(HaBoard.guard(it, HomeAssistant.board, find, c)) }
    val board = remember { HomeAssistant.board } // the one this card came from
    var asking by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    Dialog(onClose, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.padding(24.dp).widthIn(max = 640.dp).clip(RoundedCornerShape(26.dp)).background(Sys.Popup).verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(c.name ?: e?.name ?: c.entity.orEmpty(), color = Sys.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    if (e != null) Text(listOfNotNull(HaModel.describe(e), HaBoard.ago(e.changed, now)).joinToString(" · "), color = Sys.Dim, fontSize = 14.sp)
                }
                GlassButton("Close", onClick = onClose)
            }
            if (e != null) {
                if (e.domain == "camera") CameraView(e, true, Modifier.fillMaxWidth().height(320.dp))
                else DeviceCard(e, HomeAssistant.live, run)
                if (e.domain == "sensor" && e.state.toDoubleOrNull() != null) HistoryChart(listOf(e.id to c.name), 24.0, "Last 24 hours")
            }
            if (board != null && HomeAssistant.live && remember { HaBoard.canRemove(board, c) }) GlassButton("Remove from My Home") { asking = true }
        }
    }
    if (asking) AskDialog("Remove ${c.name ?: e?.name ?: "this"} from My Home?", "It goes from your Home Assistant dashboard too. The device itself stays, and you can add it again.", "Remove", { asking = false }) {
        onClose()
        HomeAssistant.edit({ board != null && HaBoard.remove(it, board, c) }) { vm.systemMessage = it ?: "Removed from My Home" }
    }
}
