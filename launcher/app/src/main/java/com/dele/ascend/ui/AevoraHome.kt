package com.dele.ascend.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dele.ascend.AppEntry
import com.dele.ascend.LauncherViewModel
import com.dele.ascend.WeatherApi
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

const val HOME_SOCKETS = "com.dele.home_sockets"
const val ECHO_APP = "org.aevora.pocket"
const val SAMSUNG_NOTES = "com.samsung.android.app.notes"

/** Opens an installed app by package, or its Play Store page when it isn't installed. */
fun openPackage(ctx: Context, pkg: String) {
    val i = ctx.packageManager.getLaunchIntentForPackage(pkg)
        ?: Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
    runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

// ── Line icons (24-unit grid), drawn so they stay crisp at any size ──────────
@Composable
fun AIcon(name: String, color: Color, size: Dp = 22.dp) {
    Canvas(Modifier.size(size)) {
        val u = this.size.width / 24f
        val st = Stroke(width = 2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(vararg pts: Float): Path = Path().apply {
            moveTo(pts[0] * u, pts[1] * u); var i = 2
            while (i < pts.size) { lineTo(pts[i] * u, pts[i + 1] * u); i += 2 }
        }
        fun line(vararg pts: Float) = drawPath(p(*pts), color, style = st)
        fun circle(cx: Float, cy: Float, r: Float) = drawCircle(color, r * u, Offset(cx * u, cy * u), style = st)
        fun rect(x: Float, y: Float, w: Float, h: Float, rr: Float) = drawRoundRect(color,
            Offset(x * u, y * u), androidx.compose.ui.geometry.Size(w * u, h * u),
            androidx.compose.ui.geometry.CornerRadius(rr * u), style = st)
        when (name) {
            "home" -> line(3f, 10f, 12f, 3f, 21f, 10f, 21f, 21f, 15f, 21f, 15f, 15f, 9f, 15f, 9f, 21f, 3f, 21f, 3f, 10f)
            "power" -> { line(12f, 3f, 12f, 11f); drawArc(color, -60f, 300f, false, Offset(5f * u, 5f * u),
                androidx.compose.ui.geometry.Size(14f * u, 14f * u), style = st) }
            "spark" -> { line(12f, 3f, 13.8f, 7.7f, 18.5f, 9.5f, 13.8f, 11.3f, 12f, 16f, 10.2f, 11.3f, 5.5f, 9.5f, 10.2f, 7.7f, 12f, 3f)
                line(18f, 15f, 18.9f, 17.1f, 21f, 18f, 18.9f, 18.9f, 18f, 21f, 17.1f, 18.9f, 15f, 18f, 17.1f, 17.1f, 18f, 15f) }
            "tools" -> { line(14.7f, 6.3f, 12f, 9f); circle(16.5f, 7.5f, 3.6f); line(12f, 9f, 3.5f, 17.5f, 6.5f, 20.5f, 15f, 12f) }
            "apps" -> { rect(4f, 4f, 6f, 6f, 1.5f); rect(14f, 4f, 6f, 6f, 1.5f); rect(4f, 14f, 6f, 6f, 1.5f); rect(14f, 14f, 6f, 6f, 1.5f) }
            "gear" -> { circle(12f, 12f, 3f); circle(12f, 12f, 7.5f)
                for (k in 0 until 8) { val a = Math.toRadians(k * 45.0); val c = kotlin.math.cos(a).toFloat(); val s = kotlin.math.sin(a).toFloat()
                    line(12f + 7.5f * c, 12f + 7.5f * s, 12f + 10f * c, 12f + 10f * s) } }
            "mic" -> { rect(9f, 3f, 6f, 11f, 3f); line(5f, 11f, 5.5f, 13.5f, 8f, 16.5f, 12f, 18f, 16f, 16.5f, 18.5f, 13.5f, 19f, 11f); line(12f, 18f, 12f, 21f) }
            "search" -> { circle(11f, 11f, 7f); line(20f, 20f, 16.5f, 16.5f) }
            "list" -> { line(9f, 6f, 20f, 6f); line(9f, 12f, 20f, 12f); line(9f, 18f, 20f, 18f)
                circle(4.5f, 6f, 0.8f); circle(4.5f, 12f, 0.8f); circle(4.5f, 18f, 0.8f) }
            "plus" -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
            "flame" -> line(12f, 3f, 15f, 7f, 17f, 11f, 17f, 14f, 15.5f, 18f, 12f, 20f, 8.5f, 18f, 7f, 14f, 8f, 11f, 10f, 13f, 10f, 9f, 12f, 3f)
            "pin" -> { line(12f, 21f, 7f, 15f, 6f, 11f, 7.5f, 6.5f, 12f, 4.5f, 16.5f, 6.5f, 18f, 11f, 17f, 15f, 12f, 21f); circle(12f, 11f, 2.2f) }
            "pen" -> { line(4f, 20f, 8f, 19f, 19f, 8f, 16f, 5f, 5f, 16f, 4f, 20f); line(14f, 7f, 17f, 10f) }
            "moon" -> line(20f, 14.5f, 17f, 16.5f, 13f, 16.5f, 9.5f, 14.5f, 7.5f, 11f, 7.5f, 7f, 9.5f, 4f, 6f, 6f, 4f, 10f, 4.5f, 14.5f, 7f, 18f, 11f, 20f, 15.5f, 19.5f, 20f, 14.5f)
            "bolt" -> line(13f, 2.5f, 5f, 13.5f, 11.5f, 13.5f, 10.5f, 21.5f, 19f, 10f, 12.5f, 10f, 13f, 2.5f)
            "thermo" -> { line(10f, 14.5f, 10f, 5f, 11f, 3.5f, 13f, 3.5f, 14f, 5f, 14f, 14.5f); circle(12f, 17.5f, 3.5f); line(12f, 15f, 12f, 8f) }
            "cube" -> { line(12f, 3f, 20f, 7.5f, 20f, 16.5f, 12f, 21f, 4f, 16.5f, 4f, 7.5f, 12f, 3f); line(4f, 7.5f, 12f, 12f, 20f, 7.5f); line(12f, 12f, 12f, 21f) }
            "chart" -> { line(4f, 4f, 4f, 20f, 20f, 20f); line(7f, 16f, 11f, 11f, 14f, 14f, 19f, 7f) }
            "trash" -> { line(4f, 7f, 20f, 7f); line(9f, 7f, 9f, 4f, 15f, 4f, 15f, 7f); line(6f, 7f, 7f, 20f, 17f, 20f, 18f, 7f) }
            "close" -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
            "key" -> { circle(8f, 12f, 4f); line(12f, 12f, 21f, 12f, 21f, 15f); line(17f, 12f, 17f, 15f) }
            "grid" -> { rect(3.5f, 3.5f, 7.5f, 7.5f, 2f); rect(13f, 3.5f, 7.5f, 7.5f, 2f); rect(3.5f, 13f, 7.5f, 7.5f, 2f); rect(13f, 13f, 7.5f, 7.5f, 2f) }
            "image" -> { rect(3f, 4.5f, 18f, 15f, 2.5f); circle(8f, 9.5f, 1.8f); line(4f, 18f, 9f, 12.5f, 13f, 16f, 16.5f, 13f, 20f, 17f) }
            "lock" -> { rect(5f, 11f, 14f, 9f, 2.5f); drawArc(color, 180f, 180f, false, Offset(8f * u, 5f * u), androidx.compose.ui.geometry.Size(8f * u, 8f * u), style = st); line(8f, 9f, 8f, 11f); line(16f, 9f, 16f, 11f); circle(12f, 15.3f, 1.2f) }
            "clock" -> { circle(12f, 12f, 9f); line(12f, 12f, 12f, 7f); line(12f, 12f, 15.5f, 14f) }
            "scan" -> { drawPath(p(4f, 8f, 4f, 4f, 8f, 4f), color, style = st); drawPath(p(16f, 4f, 20f, 4f, 20f, 8f), color, style = st)
                drawPath(p(20f, 16f, 20f, 20f, 16f, 20f), color, style = st); drawPath(p(8f, 20f, 4f, 20f, 4f, 16f), color, style = st); line(7f, 12f, 17f, 12f) }
            "info" -> { circle(12f, 12f, 9f); circle(12f, 8f, 0.7f); line(12f, 11f, 12f, 16.5f) }
            "palette" -> { drawArc(color, 0f, 360f, false, Offset(3f * u, 3f * u), androidx.compose.ui.geometry.Size(18f * u, 18f * u), style = st); circle(8f, 9f, 1.1f); circle(12f, 7.5f, 1.1f); circle(16f, 9f, 1.1f) }
            "drop" -> line(12f, 3f, 8f, 8.5f, 6f, 12.5f, 6f, 15.5f, 7.5f, 18.8f, 10.2f, 20.6f, 13.8f, 20.6f, 16.5f, 18.8f, 18f, 15.5f, 18f, 12.5f, 16f, 8.5f, 12f, 3f)
            "plug" -> { line(9f, 3f, 9f, 8f); line(15f, 3f, 15f, 8f); line(6f, 8f, 18f, 8f, 18f, 12f, 16f, 15.5f, 12f, 17f, 8f, 15.5f, 6f, 12f, 6f, 8f); line(12f, 17f, 12f, 21f) }
            "screen" -> { rect(3f, 4f, 18f, 12.5f, 2.5f); line(12f, 16.5f, 12f, 20f); line(8f, 20f, 16f, 20f) }
            "bag" -> { rect(4f, 8f, 16f, 12.5f, 3f); line(8.5f, 11f, 8.5f, 6.5f, 10f, 4f, 14f, 4f, 15.5f, 6.5f, 15.5f, 11f) }
            "lamp" -> { line(9f, 17f, 9f, 15.5f, 6.8f, 13f, 6f, 10f, 7f, 6.5f, 9.5f, 4.2f, 12f, 3.5f, 14.5f, 4.2f, 17f, 6.5f, 18f, 10f, 17.2f, 13f, 15f, 15.5f, 15f, 17f, 9f, 17f); line(10f, 20.5f, 14f, 20.5f) }
            "swap" -> { line(4f, 8.5f, 20f, 8.5f, 16f, 4.5f); line(20f, 15.5f, 4f, 15.5f, 8f, 19.5f) }
            "ring" -> { circle(12f, 12f, 8.5f); circle(12f, 12f, 4f) }
            "wind" -> { line(3f, 9f, 14f, 9f, 16.5f, 7.5f, 16f, 5f, 13.5f, 4.5f); line(3f, 13f, 19f, 13f, 21f, 15f, 19.5f, 17.5f, 17f, 17f); line(3f, 17f, 11f, 17f, 12.5f, 19f, 11f, 20.8f) }
            "check" -> line(4.5f, 12.5f, 10f, 18f, 20f, 6.5f)
            "play" -> line(8f, 5f, 19f, 12f, 8f, 19f, 8f, 5f)
            "stop" -> rect(6f, 6f, 12f, 12f, 2.5f)
            "split" -> { rect(3f, 5f, 18f, 14f, 2.5f); line(12f, 5f, 12f, 19f) }
            "battery" -> { rect(3f, 7f, 15.5f, 10f, 2.5f); line(21f, 10.5f, 21f, 13.5f); line(7f, 10.5f, 7f, 13.5f); line(11f, 10.5f, 11f, 13.5f) }
            "bell" -> { line(5f, 17f, 6.5f, 14.5f, 6.5f, 10f, 8.2f, 6.5f, 12f, 5f, 15.8f, 6.5f, 17.5f, 10f, 17.5f, 14.5f, 19f, 17f, 5f, 17f); line(10.5f, 20.3f, 13.5f, 20.3f) }
            "wifi" -> { line(3f, 9.5f, 7f, 6.8f, 12f, 5.8f, 17f, 6.8f, 21f, 9.5f); line(6.5f, 13.3f, 12f, 11.2f, 17.5f, 13.3f); circle(12f, 17.6f, 0.9f) }
            "sun" -> { circle(12f, 12f, 4f); for (k in 0 until 8) { val a = Math.toRadians(k * 45.0); val c = kotlin.math.cos(a).toFloat(); val s = kotlin.math.sin(a).toFloat()
                    line(12f + 7.2f * c, 12f + 7.2f * s, 12f + 9.2f * c, 12f + 9.2f * s) } }
            "sound" -> { line(4f, 9.5f, 8f, 9.5f, 12.5f, 5.5f, 12.5f, 18.5f, 8f, 14.5f, 4f, 14.5f, 4f, 9.5f); line(16f, 9f, 17.5f, 12f, 16f, 15f); line(19f, 6.5f, 21f, 12f, 19f, 17.5f) }
            "door" -> { rect(6f, 3f, 12f, 18f, 1.5f); circle(14.6f, 12.3f, 0.7f); line(3f, 21f, 21f, 21f) }
            "blinds" -> { line(4f, 4f, 20f, 4f); line(6f, 8f, 18f, 8f); line(6f, 12f, 18f, 12f); line(6f, 16f, 18f, 16f); line(12f, 16f, 12f, 20.5f) }
            "shield" -> line(12f, 3f, 19f, 5.8f, 19f, 11.5f, 17f, 16.5f, 12f, 21f, 7f, 16.5f, 5f, 11.5f, 5f, 5.8f, 12f, 3f)
            "eye" -> { line(2.5f, 12f, 6.5f, 7.8f, 12f, 6f, 17.5f, 7.8f, 21.5f, 12f, 17.5f, 16.2f, 12f, 18f, 6.5f, 16.2f, 2.5f, 12f); circle(12f, 12f, 2.8f) }
            "minus" -> line(5f, 12f, 19f, 12f)
            "bluetooth" -> line(7f, 7.5f, 17f, 16.5f, 12f, 21f, 12f, 3f, 17f, 7.5f, 7f, 16.5f)
            "plane" -> line(3f, 11f, 21f, 3f, 14f, 21f, 11f, 13f, 3f, 11f)
            "link" -> { drawArc(color, 90f, 180f, false, Offset(3f * u, 8f * u), androidx.compose.ui.geometry.Size(8f * u, 8f * u), style = st); line(7f, 8f, 10.5f, 8f); line(7f, 16f, 10.5f, 16f)
                drawArc(color, -90f, 180f, false, Offset(13f * u, 8f * u), androidx.compose.ui.geometry.Size(8f * u, 8f * u), style = st); line(13.5f, 8f, 17f, 8f); line(13.5f, 16f, 17f, 16f); line(8.5f, 12f, 15.5f, 12f) }
            "storage" -> { rect(3.5f, 4f, 17f, 7f, 2f); rect(3.5f, 13f, 17f, 7f, 2f); circle(7.3f, 7.5f, 0.6f); circle(7.3f, 16.5f, 0.6f) }
            "globe" -> { circle(12f, 12f, 9f); line(3f, 12f, 21f, 12f); drawOval(color, Offset(8f * u, 3f * u), androidx.compose.ui.geometry.Size(8f * u, 18f * u), style = st) }
            "person" -> { circle(12f, 7.5f, 4f); line(4.5f, 20.5f, 5.5f, 16.8f, 8.5f, 14.8f, 15.5f, 14.8f, 18.5f, 16.8f, 19.5f, 20.5f) }
            "up" -> line(5f, 15f, 12f, 8f, 19f, 15f)
            "down" -> line(5f, 9f, 12f, 16f, 19f, 9f)
            "refresh" -> { drawArc(color, -50f, 290f, false, Offset(4.5f * u, 4.5f * u), androidx.compose.ui.geometry.Size(15f * u, 15f * u), style = st); line(17.2f, 2.8f, 17f, 6.8f, 13f, 6.6f) }
            else -> circle(12f, 12f, 8f)
        }
    }
}

private fun greeting(h: Int) = when (h) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" }

/** Design D: the Novrin home page (the side menu or taskbar is drawn around every page by the app). */
@Composable
fun AevoraHome(
    vm: LauncherViewModel,
    now: LocalDateTime,
    onHub: (String) -> Unit,
    onApps: () -> Unit,
    onSearch: () -> Unit,
    onAsk: (String) -> Unit,
    onLong: (AppEntry) -> Unit,
    widgets: @Composable ColumnScope.() -> Unit,
) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (Sys.compact) 14.dp else 24.dp, vertical = if (Sys.compact) 12.dp else 18.dp),
        verticalArrangement = Arrangement.spacedBy(if (Sys.compact) 12.dp else 16.dp)) {
        Header(vm, now, onSearch, ctx)
        Hubs(onHub)
        if (Sys.landscape) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Favourites(vm, Modifier.weight(1.6f), onApps, onLong, cols = 6)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    SmartCard(ctx, onOpen = { onHub("smart") }); TodayCard(vm, onAsk)
                }
            }
        } else if (Sys.compact) {
            // Phone: everything in one column.
            Favourites(vm, Modifier.fillMaxWidth(), onApps, onLong, cols = 4)
            SmartCard(ctx, Modifier.fillMaxWidth(), onOpen = { onHub("smart") })
            TodayCard(vm, onAsk, Modifier.fillMaxWidth())
        } else {
            Favourites(vm, Modifier.fillMaxWidth(), onApps, onLong, cols = 6)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                SmartCard(ctx, Modifier.weight(1f), onOpen = { onHub("smart") }); TodayCard(vm, onAsk, Modifier.weight(1f))
            }
        }
        Card(Modifier.fillMaxWidth(), "Novrin apps", "See all", { onHub(Section.NOVRIN.hub) }) { NovrinAppsStrip(vm) }
        widgets()
    }
}

/** The menu in groups; the last one stays at the bottom, within reach. */
private val MENU = listOf(
    listOf(Section.HOME, Section.MY_HOME),
    listOf(Section.AI, Section.TOOLS, Section.FIELD, Section.NOTES),
    listOf(Section.NOVRIN, Section.APPS),
)
private val MENU_END = listOf(Section.SEARCH, Section.SETTINGS)

/**
 * The Novrin menu beside every page: one tall glass panel. Symbols are plain lines, and only the page you are on
 * lights up in its own colour. Symbol and name sit side by side when the tablet lies down, and stack when it stands up.
 */
@Composable
fun SideMenu(current: Section, onPick: (Section) -> Unit) {
    val full = Sys.landscape
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.padding(start = 14.dp, top = 10.dp, bottom = 14.dp).width(if (full) 212.dp else 98.dp).fillMaxHeight()
        .glassPanel(RoundedCornerShape(30.dp), strong = true)) {
        val tall = maxHeight
        // On a short screen the menu scrolls; otherwise it fills the panel, with the last group at the bottom.
        Column(Modifier.verticalScroll(rememberScrollState()).heightIn(min = tall).padding(9.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(if (full) 3.dp else 5.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = if (full) 13.dp else 0.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (full) Arrangement.spacedBy(12.dp) else Arrangement.Center) {
                    AscendMark(30)
                    if (full) Text("Novrin", color = Sys.Text, fontSize = 22.sp, fontWeight = FontWeight.Light)
                }
                MENU.forEachIndexed { n, group ->
                    if (n > 0) MenuLine()
                    group.forEach { MenuRow(it, it == current, full) { onPick(it) } }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(if (full) 3.dp else 5.dp)) {
                MenuLine()
                MENU_END.forEach { MenuRow(it, it == current, full) { onPick(it) } }
            }
        }
    }
}

@Composable
private fun MenuLine() = Box(Modifier.padding(horizontal = 14.dp, vertical = 5.dp).fillMaxWidth().height(1.dp).background(Sys.Text.copy(alpha = 0.13f)))

@Composable
private fun MenuRow(section: Section, on: Boolean, full: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(21.dp)
    val lit by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, androidx.compose.animation.core.tween(280), label = "menu")
    val p = section.palette
    val look = Modifier.fillMaxWidth().clip(shape)
        .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(p.bright.copy(alpha = 0.42f * lit), p.main.copy(alpha = 0.55f * lit))))
        .border(1.dp, Color.White.copy(alpha = 0.34f * lit), shape)
        .selectable(selected = on, role = Role.Tab, onClick = onClick)
    val colour = if (on) Sys.Text else Sys.Text.copy(alpha = 0.84f)
    val weight = if (on) FontWeight.SemiBold else FontWeight.Normal
    val symbol: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { size ->
        Box(Modifier.size(size), contentAlignment = Alignment.Center) { if (on) Emblem(section, size) else AIcon(section.icon, colour, size * 0.66f) }
    }
    if (full) Row(look.padding(horizontal = 11.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        symbol(36.dp)
        Text(section.label, color = colour, fontSize = 16.sp, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis)
    } else Column(look.padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        symbol(40.dp)
        Text(section.label, color = colour, fontSize = 12.sp, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Phone: the menu is a bar along the bottom. The rest is one tap away on the home page. */
@Composable
fun BottomMenu(current: Section, onPick: (Section) -> Unit) {
    Row(Modifier.fillMaxWidth().glassPanel(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp), strong = true).padding(horizontal = 6.dp, vertical = 6.dp)) {
        listOf(Section.HOME, Section.MY_HOME, Section.TOOLS, Section.NOVRIN, Section.APPS, Section.SETTINGS).forEach { s ->
            val on = s == current
            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(if (on) Sys.Text.copy(alpha = 0.12f) else Color.Transparent)
                .selectable(selected = on, role = Role.Tab) { onPick(s) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) { if (on) Emblem(s, 30.dp) else AIcon(s.icon, Sys.Text.copy(alpha = 0.84f), 21.dp) }
                Text(if (s == Section.NOVRIN) "Novrin" else s.label, color = if (on) Sys.Text else Sys.Text.copy(alpha = 0.78f), fontSize = 10.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Header(vm: LauncherViewModel, now: LocalDateTime, onSearch: () -> Unit, ctx: Context) {
    val name = vm.playerName.lowercase().replaceFirstChar { it.uppercase() }.ifBlank { "there" }
    val w = vm.weather
    val line = buildString {
        append(now.format(DateTimeFormatter.ofPattern("EEEE d MMMM · HH:mm")))
        if (w != null) append(" · ${w.temp}° ${w.label.lowercase()}")
    }
    val titleBlock: @Composable () -> Unit = {
        Column {
            Text("${greeting(now.hour)}, $name", color = Sys.Text, fontSize = if (Sys.compact) 28.sp else 38.sp, fontWeight = FontWeight.Light, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(line, color = Sys.Dim, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    val tools: @Composable RowScope.(Modifier) -> Unit = { m ->
        Row(m.height(50.dp).glassPanel(RoundedCornerShape(25.dp), strong = true).clickable { onSearch() }.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AIcon("search", Sys.Dim, 20.dp)
            Text(if (Sys.compact) "Search" else "Search apps, tools and settings", color = Sys.Dim, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        GoButton("mic", "ECHO", if (Sys.compact) 58.dp else 70.dp) { openPackage(ctx, ECHO_APP) }
    }
    if (Sys.landscape) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.weight(1f)) { titleBlock() }
            tools(Modifier.width(340.dp))
        }
    } else {
        titleBlock()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { tools(Modifier.weight(1f)) }
    }
}

@Composable
private fun Hubs(onHub: (String) -> Unit) {
    val ctx = LocalContext.current
    val tiles = listOf(
        Section.AI to "ECHO · Claude · ChatGPT · Gemini",
        Section.TOOLS to "Simulators · Steam · Calculators",
        Section.FIELD to "Shifts · Site notes · Navigation",
        Section.NOTES to "Samsung Notes · Pen Pad",
    )
    tiles.chunked(if (Sys.compact) 2 else 4).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            row.forEach { (section, sub) ->
                Column(Modifier.weight(1f).glassPanel(RoundedCornerShape(18.dp)).clickable(role = Role.Button) {
                    // Pen & Notes: Samsung Notes when it's on the tablet, otherwise the Pen & Notes page.
                    val notes = if (section == Section.NOTES) ctx.packageManager.getLaunchIntentForPackage(SAMSUNG_NOTES) else null
                    if (notes != null) runCatching { ctx.startActivity(notes.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } else onHub(section.hub)
                }.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Emblem(section, 58.dp)
                    Text(section.label, color = Sys.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(sub, color = Sys.Dim, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun Card(modifier: Modifier = Modifier, title: String, action: String? = null, onAction: () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.glassPanel(RoundedCornerShape(18.dp)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Sys.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (action != null) Text(action, color = Sys.Cyan, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onAction() }.padding(6.dp))
        }
        content()
    }
}

@Composable
private fun Favourites(vm: LauncherViewModel, modifier: Modifier, onApps: () -> Unit, onLong: (AppEntry) -> Unit, cols: Int) {
    val mode = vm.currentMode(LocalDateTime.now())
    val apps = vm.homeApps(mode)
    Card(modifier, "Favourites", "All apps", onApps) {
        if (apps.isEmpty()) Text("Long-press any app in All apps to add it here.", color = Sys.Dim, fontSize = 13.sp)
        else AppGrid(apps.take(cols * 3), onClick = { vm.launch(it) }, onLong = onLong, size = 56, cols = cols,
            onMove = { from, to -> vm.move("home_${mode.name}", apps, from, to) })
    }
}

@Composable
private fun SmartCard(ctx: Context, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    Card(modifier, "My Home", "Open", onOpen) {
        SmartQuickList(onOpen)
    }
}

@Composable
private fun TodayCard(vm: LauncherViewModel, onAsk: (String) -> Unit, modifier: Modifier = Modifier) {
    Card(modifier, "Today", "+ Add", { onAsk("task") }) {
        val agenda = vm.agenda.orEmpty().take(2)
        agenda.forEach { a ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(a.time, color = Sys.Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(a.title, color = Sys.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val open = vm.tasks.withIndex().filter { !it.value.done }.take(3)
        open.forEach { (i, t) ->
            Row(Modifier.fillMaxWidth().clickable { vm.toggleTask(i) }, verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(16.dp).clip(CircleShape).background(Sys.Dim.copy(alpha = 0.25f)))
                Text(t.text, color = Sys.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (agenda.isEmpty() && open.isEmpty()) Text("Nothing planned. Tap + Add for a task.", color = Sys.Dim, fontSize = 13.sp)
    }
}

/** Lenovo-style (left) or Surface-style (centred) taskbar, under every page. */
@Composable
fun Taskbar(nav: String, vm: LauncherViewModel, page: Int, onHome: () -> Unit, onApps: () -> Unit, onSettings: () -> Unit, onSearch: () -> Unit, onSmart: () -> Unit = {}) {
    val ctx = LocalContext.current
    val now = rememberMinute()
    val centred = nav == "FLUENT"
    if (Sys.compact) {
        // Phone: the same taskbar buttons, spread evenly to fit the width (no pinned apps or clock).
        Row(Modifier.fillMaxWidth().height(60.dp).glassPanel(RoundedCornerShape(0.dp), strong = true).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            listOf<Triple<String, Boolean, () -> Unit>>(
                Triple("home", page == 0, onHome), Triple("apps", page == 2, onApps), Triple("search", page == 3, onSearch),
                Triple("power", false, onSmart), Triple("mic", false) { openPackage(ctx, ECHO_APP) }, Triple("gear", false, onSettings),
            ).forEach { (icon, on, act) -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { TaskIcon(icon, on, act) } }
        }
        return
    }
    Row(Modifier.fillMaxWidth().height(60.dp).glassPanel(RoundedCornerShape(0.dp), strong = true).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (centred) Spacer(Modifier.weight(1f))
        TaskIcon("home", page == 0, onHome)
        TaskIcon("apps", page == 2, onApps)
        TaskIcon("search", page == 3, onSearch)
        TaskIcon("power", false, onSmart)
        TaskIcon("mic", false) { openPackage(ctx, ECHO_APP) }
        val dock = vm.dock().take(5)
        if (dock.isNotEmpty()) Box(Modifier.width((dock.size * 54).dp)) {
            AppGrid(dock, onClick = { vm.launch(it) }, onLong = {}, size = 38, cols = dock.size, showLabel = false, fit = false)
        }
        Spacer(Modifier.weight(1f))
        TaskIcon("gear", false, onSettings)
        Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), color = Sys.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun TaskIcon(icon: String, accent: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(if (accent) Sys.Cyan.copy(alpha = 0.20f) else Color.Transparent)
        .clickable { onClick() }, contentAlignment = Alignment.Center) { AIcon(icon, if (accent) Sys.Cyan else Sys.Text, 22.dp) }
}

/** Design E: standby / hub mode, shown while the tablet charges and sits idle. Dims softly at night. */
@Composable
fun StandbyScreen(vm: LauncherViewModel, now: LocalDateTime, onExit: () -> Unit) {
    val ctx = LocalContext.current
    val night = now.hour >= 22 || now.hour < 6
    // The standby always matches the home screen's look (light stays light, dark stays dark);
    // after 22:00 it only dims a touch for the eyes.
    val fg = Sys.Text
    val dim = Sys.Dim
    val shade = Sys.Bg
    val onAccent = if (Sys.theme.light) Color.White else Sys.Bg
    androidx.compose.runtime.DisposableEffect(Unit) { Glass.night = false; onDispose { Glass.night = false } }
    Box(Modifier.fillMaxSize().clickable(interactionSource = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
        indication = null) { onExit() }) {
        // Layer 1: the Novrin wave. Layer 2: a soft shade so the clock always reads clearly.
        GlassWallpaper()
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.horizontalGradient(
            listOf(shade.copy(alpha = 0.62f), shade.copy(alpha = 0.25f), shade.copy(alpha = 0.10f)))))
        // Layer 3: content, clear of the status and navigation bars.
        val content: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(now.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), color = dim, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), color = fg, fontSize = 156.sp,
                        fontWeight = FontWeight.Light, lineHeight = 160.sp, letterSpacing = (-4).sp)
                    vm.weather?.let { w ->
                        Text("${WeatherApi.symbol(w.code)}  ${w.temp}°  ${w.label}", color = fg, fontSize = 24.sp)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    GoButton("mic", "ECHO") { openPackage(ctx, ECHO_APP) }
                    Row(Modifier.height(62.dp).glassPanel(RoundedCornerShape(31.dp), strong = true).clickable { com.dele.ascend.SmartHome.openRequested = true; onExit() }
                        .padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AIcon("power", fg, 22.dp)
                        Text("My Home", color = fg, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        val cards: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
                vm.weather?.let { w ->
                    StandbyCard("Weather", "${w.temp}°  ${w.label}", "High ${w.high}° · Low ${w.low}° · Rain ${w.rainChance}% · Sunset ${w.sunset}")
                }
                val next = vm.agenda?.firstOrNull()
                val task = vm.tasks.firstOrNull { !it.done }
                StandbyCard("Coming up", next?.let { "${it.time}  ${it.title}" } ?: task?.text ?: "Nothing else today",
                    if (next == null && task == null) "Enjoy your evening" else "Tap anywhere to return home")
                com.dele.ascend.AevoraNotifications.playing.value?.let { p ->
                    // Now playing, with play / pause and skip, right on the standby.
                    Column(Modifier.fillMaxWidth().glassPanel(RoundedCornerShape(24.dp)).padding(horizontal = 22.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Now playing · ${p.app}", color = dim, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text(p.title, color = fg, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (p.artist.isNotBlank()) Text(p.artist, color = dim, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            val t = p.controller.transportControls
                            listOf("⏮" to { t.skipToPrevious() }, (if (p.playing) "⏸" else "▶") to { if (p.playing) t.pause() else t.play() }, "⏭" to { t.skipToNext() })
                                .forEach { (icon, act) ->
                                    Box(Modifier.size(46.dp).clip(RoundedCornerShape(23.dp)).background(fg.copy(alpha = 0.08f)).clickable { runCatching { act() } },
                                        contentAlignment = Alignment.Center) { Text(icon, color = fg, fontSize = 18.sp) }
                                }
                        }
                    }
                }
                val sh = com.dele.ascend.SmartHome
                val onCount = sh.devices.count { sh.states[it.id]?.on == true }
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                if (com.dele.ascend.home.HomeAssistant.linked) Column(Modifier.fillMaxWidth().glassPanel(RoundedCornerShape(24.dp)).padding(horizontal = 22.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("My Home", color = dim, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    HomeQuickList(null)
                }
                // My Home: switch up to four sockets without leaving standby.
                else Column(Modifier.fillMaxWidth().glassPanel(RoundedCornerShape(24.dp)).padding(horizontal = 22.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("My Home" + if (sh.linked) " · " + (if (onCount == 0) "everything off" else "$onCount on") else "", color = dim, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    if (!sh.linked) Text("Not set up yet", color = fg, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    else Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        sh.devices.filter { !it.sensor }.sortedByDescending { sh.states[it.id]?.on == true }.take(4).forEach { d ->
                            val on = sh.states[d.id]?.on == true
                            Text(d.name, color = if (on) onAccent else fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                                modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(if (on) Sys.Cyan else fg.copy(alpha = 0.08f))
                                    .clickable { scope.launch { runCatching { sh.setPower(d.id, !on) } } }.padding(horizontal = 14.dp, vertical = 9.dp))
                        }
                    }
                }
            }
        }
        if (Sys.landscape) Row(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 52.dp, vertical = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(40.dp)) {
            content(Modifier.weight(1.25f).fillMaxHeight())
            cards(Modifier.weight(1f).fillMaxHeight())
        } else Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 36.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp)) {
            content(Modifier.fillMaxWidth().weight(1f))
            cards(Modifier.fillMaxWidth())
        }
        if (night) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.10f))) // gentle, eyes-friendly
    }
}

@Composable
private fun StandbyCard(label: String, title: String, sub: String) {
    val fg = if (Glass.night) Color(0xFFF1F3F8) else Sys.Text
    val dim = if (Glass.night) Color(0xFFB4BBCC) else Sys.Dim
    Column(Modifier.fillMaxWidth().glassPanel(RoundedCornerShape(24.dp)).padding(horizontal = 22.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = dim, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text(title, color = fg, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, color = dim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** The current time, updated every 20 seconds. */
@Composable
fun rememberMinute(): LocalDateTime {
    val now = androidx.compose.runtime.produceState(LocalDateTime.now()) {
        while (true) { value = LocalDateTime.now(); kotlinx.coroutines.delay(20_000) }
    }
    return now.value
}

/** Shows the standby hub while the tablet is charging and has not been touched for a minute. */
@Composable
fun StandbyHost(vm: LauncherViewModel) {
    val ctx = LocalContext.current
    var charging by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        fun read(i: Intent?) {
            val s = i?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1) ?: -1
            charging = s == android.os.BatteryManager.BATTERY_STATUS_CHARGING || s == android.os.BatteryManager.BATTERY_STATUS_FULL
        }
        val r = object : android.content.BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) = read(i) }
        read(androidx.core.content.ContextCompat.registerReceiver(ctx, r,
            android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED))
        onDispose { runCatching { ctx.unregisterReceiver(r) } }
    }
    val now = androidx.compose.runtime.produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); kotlinx.coroutines.delay(5_000) }
    }
    if (charging && now.value - vm.lastTouch > 60_000) {
        // Fades in gently, above everything on the home screen.
        StandbyScreen(vm, LocalDateTime.now()) { vm.lastTouch = System.currentTimeMillis() }
    }
}
