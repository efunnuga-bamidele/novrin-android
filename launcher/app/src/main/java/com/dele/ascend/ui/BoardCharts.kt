package com.dele.ascend.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dele.ascend.home.HaBoard
import com.dele.ascend.home.HaCard
import com.dele.ascend.home.HaModel
import com.dele.ascend.home.HaPoint
import com.dele.ascend.home.HomeAssistant
import com.dele.ascend.home.objects
import com.dele.ascend.home.text
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Home Assistant's colour names, a little lighter so they stay clear on the deep background. */
fun haColor(name: String?, otherwise: Color): Color = when (name) {
    null, "state" -> otherwise
    "red" -> Color(0xFFFF6B60); "pink" -> Color(0xFFFF6FA3); "purple" -> Color(0xFFCB8BFF); "deep-purple" -> Color(0xFFB69BFF); "indigo" -> Color(0xFF9DAEFF); "blue" -> Color(0xFF6DB6FF)
    "light-blue" -> Color(0xFF5CC8FF); "cyan" -> Color(0xFF3FD9EC); "teal" -> Color(0xFF40D1BE); "green" -> Color(0xFF6BD872); "light-green" -> Color(0xFFA5DC6B); "lime" -> Color(0xFFDBE75A)
    "yellow" -> Color(0xFFFFE95A); "amber" -> Color(0xFFFFCB33); "orange" -> Color(0xFFFFA733); "deep-orange" -> Color(0xFFFF8A5C); "brown" -> Color(0xFFC79A87); "grey", "disabled" -> Color(0xFFB4B4BE)
    "light-grey" -> Color(0xFFD5D5DB); "dark-grey" -> Color(0xFF9A9AA5); "blue-grey" -> Color(0xFFA3B7C2); "black" -> Color(0xFF9A9AA5); "white" -> Color.White; "primary", "accent" -> Sys.Cyan
    else -> runCatching { Color(android.graphics.Color.parseColor(name)) }.getOrDefault(otherwise)
}

private val LINES = listOf(Color(0xFF86ABFF), Color(0xFFFFCB5C), Color(0xFFFF8A78), Color(0xFF6CDDC4), Color(0xFFC79BFF), Color(0xFFFF9CC5), Color(0xFFD3A488), Color(0xFFB5D2FF))

private fun path(points: List<HaPoint>, x: (Double) -> Float, y: (Float) -> Float) = Path().apply {
    points.forEachIndexed { i, p -> if (i == 0) moveTo(x(p.at), y(p.value)) else lineTo(x(p.at), y(p.value)) }
}

/** The small course under a tile. */
@Composable
fun TrendLine(id: String, hours: Double, color: Color, height: Dp = 44.dp) {
    val points by produceState(HomeAssistant.knownTrend(id, hours), id, hours, HomeAssistant.session) {
        while (true) { value = HomeAssistant.trend(id, hours); delay(300_000) }
    }
    Canvas(Modifier.fillMaxWidth().height(height)) {
        if (points.size < 2) return@Canvas
        val low = points.minOf { it.value }; val high = points.maxOf { it.value }; val span = (high - low).takeIf { it > 0f } ?: 1f
        val from = points.first().at; val to = points.last().at; val pad = 3.dp.toPx()
        val line = path(points, { ((it - from) / (to - from).coerceAtLeast(1.0) * size.width).toFloat() }, { size.height - pad - (it - low) / span * (size.height - pad * 2) })
        val under = Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(under, Brush.verticalGradient(listOf(color.copy(alpha = 0.30f), color.copy(alpha = 0.02f))))
        drawPath(line, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private val HOUR = DateTimeFormatter.ofPattern("HH:mm")
private val DAY = DateTimeFormatter.ofPattern("d MMM")

/** The big chart, with the values at the side and the time below. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryChart(entities: List<Pair<String, String?>>, hours: Double, title: String? = null, modifier: Modifier = Modifier) {
    val ids = entities.map { it.first }
    val data by produceState<Map<String, List<HaPoint>>?>(null, ids, hours, HomeAssistant.session) {
        while (true) { HomeAssistant.history(ids, hours)?.let { value = it }; delay(120_000) }
    }
    val measure = rememberTextMeasurer()
    val small = TextStyle(color = Sys.Dim, fontSize = 12.sp)
    val unit = ids.firstNotNullOfOrNull { HomeAssistant.entities[it]?.text("unit_of_measurement") } ?: ""
    val grid = Sys.Text.copy(alpha = 0.13f)
    Column(modifier.fillMaxWidth().glassPanel(RoundCard).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (title != null) Text(title, color = Sys.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        val all = data?.values?.flatten().orEmpty()
        if (data == null || all.size < 2) Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
            Text(if (data == null) "Loading…" else "Nothing recorded in this time.", color = Sys.Dim, fontSize = 14.sp)
        } else Canvas(Modifier.fillMaxWidth().height(230.dp).semantics { contentDescription = "Chart of ${entities.joinToString { it.second ?: it.first }}, last ${HaModel.number(hours)} hours" }) {
            val ticks = HaBoard.ticks(all.minOf { it.value }.coerceAtMost(if (unit == "W" || unit == "kWh") 0f else Float.MAX_VALUE), all.maxOf { it.value })
            val names = ticks.map { measure.measure(HaModel.number(it.toDouble()), small) }
            val left = names.maxOf { it.size.width } + 10.dp.toPx(); val bottom = size.height - 24.dp.toPx(); val top = 18.dp.toPx()
            val to = System.currentTimeMillis() / 1000.0; val from = to - hours * 3600
            val x = { t: Double -> left + ((t - from) / (to - from)).coerceIn(0.0, 1.0).toFloat() * (size.width - left) }
            val y = { v: Float -> bottom - (v - ticks.first()) / (ticks.last() - ticks.first()) * (bottom - top) }
            drawText(measure.measure(unit, small), topLeft = Offset(0f, 0f))
            ticks.forEachIndexed { i, t ->
                drawLine(grid, Offset(left, y(t)), Offset(size.width, y(t)), 1.dp.toPx())
                if (i < ticks.lastIndex || unit.isEmpty()) drawText(names[i], topLeft = Offset(left - 10.dp.toPx() - names[i].size.width, y(t) - names[i].size.height / 2f))
            }
            val every = if (hours <= 6) 1L else if (hours <= 12) 2L else if (hours <= 30) 4L else if (hours <= 72) 12L else 24L
            val zone = ZoneId.systemDefault()
            var t = Instant.ofEpochSecond(from.toLong()).atZone(zone).withMinute(0).withSecond(0).let { it.withHour((it.hour / every * every).toInt()) }.plusHours(every)
            while (t.toEpochSecond() < to) {
                val at = x(t.toEpochSecond().toDouble()); val label = measure.measure(t.format(if (t.hour == 0) DAY else HOUR), if (t.hour == 0) small.copy(color = Sys.Text, fontWeight = FontWeight.SemiBold) else small)
                drawLine(grid, Offset(at, top), Offset(at, bottom), 1.dp.toPx())
                if (at - label.size.width / 2 > left && at + label.size.width / 2 < size.width) drawText(label, topLeft = Offset(at - label.size.width / 2f, bottom + 6.dp.toPx()))
                t = t.plusHours(every)
            }
            ids.forEachIndexed { i, id ->
                data!![id]?.takeIf { it.size > 1 }?.let { drawPath(path(it, x, y), LINES[i % LINES.size], style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round)) }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) {
            entities.forEachIndexed { i, (id, name) ->
                val e = HomeAssistant.entities[id]
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(LINES[i % LINES.size]))
                    Text("${name ?: e?.name ?: id}  ${e?.let { HaModel.describe(it) } ?: ""}", color = Sys.Text, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
fun HistoryCard(card: HaCard) {
    val list = card.json.optJSONArray("entities").let { a -> if (a == null) emptyList() else (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { o -> o.text("entity")?.let { it to o.text("name") } } ?: (a.opt(i) as? String)?.let { it to null } } }
        .ifEmpty { listOfNotNull(card.entity?.let { it to card.name }) }
    HistoryChart(list, card.json.optDouble("hours_to_show", 24.0).takeIf { it.isFinite() && it > 0 } ?: 24.0, card.json.text("title"))
}

/** The round meter, with its green, amber and red parts. */
@Composable
fun GaugeCard(card: HaCard) {
    val e = card.entity?.let { HomeAssistant.entities[it] }
    val low = card.json.optDouble("min", 0.0).toFloat(); val high = card.json.optDouble("max", 100.0).toFloat().coerceAtLeast(low + 1f)
    val value = e?.state?.toFloatOrNull()?.takeIf { it.isFinite() }
    val s = card.json.optJSONObject("severity")
    val parts = if (s != null) listOf("green" to Color(0xFF55C95D), "yellow" to Color(0xFFFFB31F), "red" to Color(0xFFF2584B)).mapNotNull { (k, c) -> s.optDouble(k).takeIf { it.isFinite() }?.let { it.toFloat() to c } }.sortedBy { it.first }
        else card.json.optJSONArray("segments").objects().mapNotNull { o -> o.optDouble("from").takeIf { it.isFinite() }?.let { it.toFloat() to haColor(o.text("color"), Sys.Cyan) } }.sortedBy { it.first }
    val now = value?.coerceIn(low, high)?.let { (it - low) / (high - low) }
    val track = Sys.Text.copy(alpha = 0.14f); val hand = Sys.Text; val plain = Sys.Cyan
    Column(Modifier.fillMaxWidth().glassPanel(RoundCard).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.widthIn(max = 260.dp).fillMaxWidth().height(128.dp), contentAlignment = Alignment.BottomCenter) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 24.dp.toPx(); val r = minOf(size.width / 2, size.height) - w / 2 - 2.dp.toPx(); val c = Offset(size.width / 2, size.height - 4.dp.toPx())
                fun arc(from: Float, to: Float, color: Color) = drawArc(color, 180f + from * 180f, (to - from) * 180f, false, Offset(c.x - r, c.y - r), Size(r * 2, r * 2), style = Stroke(w))
                arc(0f, 1f, track)
                val needle = card.json.optBoolean("needle")
                if (needle && parts.isNotEmpty()) parts.forEachIndexed { i, (from, color) ->
                    val a = ((from - low) / (high - low)).coerceIn(0f, 1f); val b = parts.getOrNull(i + 1)?.let { ((it.first - low) / (high - low)).coerceIn(0f, 1f) } ?: 1f
                    if (b > a) arc(a, b, color)
                } else if (now != null) arc(0f, now, parts.lastOrNull { it.first <= (value ?: 0f) }?.second ?: plain)
                if (needle && now != null) rotate(now * 180f, c) {
                    val tip = c.x - r - w * 0.35f
                    drawPath(Path().apply { moveTo(tip, c.y); lineTo(tip + w * 1.15f, c.y - 7.dp.toPx()); lineTo(tip + w * 1.15f, c.y + 7.dp.toPx()); close() }, hand)
                }
            }
            Text(if (value == null) "–" else HaModel.describe(e), color = Sys.Text, fontSize = 30.sp, fontWeight = FontWeight.Light, maxLines = 1)
        }
        Text(card.name ?: e?.name.orEmpty(), color = Sys.Text, fontSize = 14.sp)
    }
}
