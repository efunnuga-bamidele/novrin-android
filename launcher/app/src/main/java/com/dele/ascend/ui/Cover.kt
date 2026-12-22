package com.dele.ascend.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dele.ascend.Directives
import com.dele.ascend.LauncherViewModel
import com.dele.ascend.home.HomeAssistant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** The cover screen in the Novrin look: a large thin clock, a few glass cards and one round button. */
@Composable
fun NovrinCover(vm: LauncherViewModel, now: LocalDateTime, onOpen: () -> Unit) {
    val style = vm.coverStyle
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight && maxWidth > 700.dp
        val clock = if (maxWidth < 480.dp) 96.sp else 148.sp
        when {
            style == "MINIMAL" -> Clock(vm, now, clock, details = false, Modifier.align(Alignment.Center))
            wide -> Row(Modifier.fillMaxSize().padding(bottom = 130.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Clock(vm, now, clock, details = true, Modifier.weight(1f))
                if (style != "CLOCK") Cards(vm, style, now, Modifier.weight(1f))
            }
            else -> Column(Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(top = 72.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(36.dp)) {
                Clock(vm, now, clock, details = true)
                Cards(vm, style, now, Modifier.widthIn(max = 560.dp))
            }
        }
        Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
            GoButton("home", "Open", 78.dp, onClick = onOpen)
            Text("Or swipe up", color = Sys.Dim, fontSize = 14.sp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Clock(vm: LauncherViewModel, now: LocalDateTime, size: androidx.compose.ui.unit.TextUnit, details: Boolean, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), color = Sys.Text, fontSize = size, lineHeight = size, fontWeight = FontWeight.Thin, maxLines = 1)
        Text(now.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), color = Sys.Text, fontSize = 22.sp, fontWeight = FontWeight.Light)
        if (details) FlowRow(Modifier.padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            vm.weather?.let { Pill("sun", listOf("${it.temp}° ${it.label}", vm.weatherPlace).filter { t -> t.isNotBlank() }.joinToString(" · ")) }
            vm.nextAlarm?.let { Pill("clock", "Alarm $it") }
            if (HomeAssistant.live) {
                val on = HomeAssistant.rooms.sumOf { r -> r.entities.count { (it.startsWith("light.") || it.startsWith("switch.")) && HomeAssistant.entities[it]?.isOn == true } }
                Pill("home", if (on == 0) "Everything is off" else "$on on at home")
            }
        }
    }
}

@Composable
private fun Pill(icon: String, text: String) {
    Row(Modifier.glassPanel(RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AIcon(icon, Sys.Cyan, 18.dp)
        Text(text, color = Sys.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Cards(vm: LauncherViewModel, style: String, now: LocalDateTime, modifier: Modifier) {
    val open = vm.tasks.filter { !it.done }
    when (style) {
        "STATUS" -> GlassCard("Today", modifier) {
            Text(if (open.isEmpty()) "Nothing left to do." else "${open.size} ${if (open.size == 1) "task" else "tasks"} to do", color = Sys.Text, fontSize = 17.sp)
            open.take(3).forEach { Text(it.text, color = Sys.Dim, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        "FOCUS" -> GlassCard("Focus", modifier) {
            Text(Directives.today(now.toLocalDate()), color = Sys.Text, fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Start)
            open.firstOrNull()?.let { Text("First: ${it.text}", color = Sys.Cyan, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        "AGENDA" -> GlassCard("Coming up", modifier) {
            val items = vm.agenda
            if (items.isNullOrEmpty()) Text("Nothing planned.", color = Sys.Dim, fontSize = 16.sp)
            items?.take(5)?.forEach { e ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(e.title, Modifier.weight(1f), color = Sys.Text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(e.time, color = Sys.Cyan, fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable
private fun GlassCard(title: String, modifier: Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().glassPanel(RoundedCornerShape(22.dp), strong = true).padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, color = Sys.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        content()
    }
}

/** The same coloured light as [NovrinBackdrop], as a picture for the device's own lock screen. */
fun novrinPicture(palette: Palette, w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
    val c = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    paint.shader = LinearGradient(0f, h * 0.2f, w.toFloat(), h * 0.8f, palette.deep.toArgb(), palette.dark.toArgb(), Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    fun glow(alpha: Float, x: Float, y: Float, radius: Float) {
        paint.shader = RadialGradient(x * w, y * w, radius * w, palette.main.copy(alpha = alpha).toArgb(), palette.main.copy(alpha = 0f).toArgb(), Shader.TileMode.CLAMP)
            .apply { setLocalMatrix(Matrix().apply { setScale(1f, h.toFloat() / w) }) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    }
    glow(0.55f, 0.95f, 1f, 0.60f)
    glow(0.80f, 0.30f, 0.20f, 0.56f)
}
