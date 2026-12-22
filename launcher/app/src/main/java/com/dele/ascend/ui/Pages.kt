package com.dele.ascend.ui

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dele.ascend.AppEntry
import com.dele.ascend.LauncherViewModel
import com.dele.ascend.NovrinApp
import com.dele.ascend.NovrinApps
import com.dele.ascend.OpenMode
import com.dele.ascend.Splitter

/** The space around a page's content. */
fun Modifier.pageSpace(): Modifier = padding(horizontal = if (Sys.compact) 14.dp else 26.dp, vertical = if (Sys.compact) 12.dp else 22.dp)

/** A section's own page beside the menu: AI, Tools, Field work and Pen & Notes. */
@Composable
fun SectionPage(section: Section, vm: LauncherViewModel, onAsk: (String) -> Unit, onSettings: () -> Unit, onSplitPicker: () -> Unit) {
    val ctx = LocalContext.current
    var mode by remember { mutableStateOf(OpenMode.FULL) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).pageSpace(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        PageHeader(section) {
            // One round button for what you most likely came for.
            when (section) {
                Section.AI -> GoButton("mic", "ECHO") { openPackage(ctx, ECHO_APP) }
                Section.NOTES -> GoButton("pen", "Pen Pad") { vm.showPenPad = true }
                Section.FIELD -> if (vm.shiftStart > 0L) GoButton("stop", "End shift") { vm.endShift() } else GoButton("play", "Start") { vm.startShift() }
                else -> Unit
            }
        }
        PopupBody(true, Modifier.fillMaxWidth()) {
            HubContent(section.hub, vm, mode, { mode = it }, page = true, onAsk = onAsk, onSettings = onSettings, onSplitPicker = onSplitPicker,
                open = { Splitter.open(ctx, it, mode) }, onDone = {})
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Assistants and note apps as tiles: your installed app's own icon, or an emblem when it opens on the web. */
@Composable
fun LinkTiles(links: List<Triple<String, String, String>>, vm: LauncherViewModel, icon: String, open: (Intent) -> Unit) {
    val ctx = LocalContext.current
    links.forEach { (name, pkg, url) ->
        val app = vm.apps.firstOrNull { it.packageName == pkg }
        Column(Modifier.size(width = LocalPopupTileWidth.current, height = 150.dp).glassPanel(RoundedCornerShape(18.dp))
            .clickable(role = Role.Button) { open(appOrWeb(ctx, pkg, url)) }.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
            if (app != null) Image(app.icon, null, Modifier.size(56.dp)) else Emblem(icon, Sys.section.palette, Sys.section.body, 56.dp)
            Text(name.removePrefix("✦ "), color = Sys.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (app != null) "Open" else if (url.isBlank()) "Get it" else "On the web", color = Sys.Dim, fontSize = 12.sp, maxLines = 1)
        }
    }
}

// ── Novrin apps ──────────────────────────────────────────────────

private fun emblemOf(app: NovrinApp): Triple<String, Palette, EmblemBody> = when (app.storeId) {
    "aevora-echo" -> Triple("mic", Palette.BLUE, EmblemBody.CIRCLE)
    "novrin-store" -> Triple("bag", Palette.VIOLET, EmblemBody.SQUARE)
    "aevora-agent" -> Triple("screen", Palette.INDIGO, EmblemBody.FOLDED)
    "novrin-vpn" -> Triple("key", Palette.INDIGO, EmblemBody.CIRCLE)
    "novrin-shield" -> Triple("shield", Palette.TEAL, EmblemBody.SQUARE)
    "aevora-kids" -> Triple("sun", Palette.ORANGE, EmblemBody.DROP)
    "aevora-parent" -> Triple("home", Palette.TEAL, EmblemBody.DOME)
    "circuit-lab" -> Triple("bolt", Palette.BLUE, EmblemBody.DIAMOND)
    "aurora-pos" -> Triple("list", Palette.ORANGE, EmblemBody.FOLDED)
    "wildkin" -> Triple("flame", Palette.PINK, EmblemBody.DROP)
    else -> Triple("cube", Palette.GREEN, EmblemBody.SQUARE)
}

@Composable
private fun NovrinAppIcon(app: NovrinApp, installed: AppEntry?, size: Int) {
    if (installed != null) Image(installed.icon, null, Modifier.size(size.dp))
    else { val (icon, palette, body) = emblemOf(app); Emblem(icon, palette, body, size.dp) }
}

private fun openNovrin(ctx: android.content.Context, vm: LauncherViewModel, app: NovrinApp) {
    if (!NovrinApps.open(ctx, app)) vm.systemMessage = "Couldn't open ${app.name}."
}

/** Every Novrin app for Android: open the ones you have, install the others from the Novrin Store. */
@Composable
fun NovrinAppsPage(vm: LauncherViewModel) {
    val ctx = LocalContext.current
    val have = NovrinApps.ALL.associateWith { a -> vm.apps.firstOrNull { it.packageName == a.pkg } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).pageSpace(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        val missing = have.count { it.value == null }
        PageHeader(Section.NOVRIN, if (missing == 0) "You have them all" else "${have.size - missing} on this device · $missing to install") {
            GoButton("bag", "Store") { openNovrin(ctx, vm, NovrinApps.ALL.first { it.pkg == NovrinApps.STORE }) }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cols = (maxWidth.value / 300f).toInt().coerceIn(1, 4)
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                NovrinApps.ALL.chunked(cols).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        row.forEach { app ->
                            val installed = have[app]
                            Row(Modifier.weight(1f).glassPanel(RoundedCornerShape(18.dp)).clickable(role = Role.Button) { openNovrin(ctx, vm, app) }.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                NovrinAppIcon(app, installed, 54)
                                Column(Modifier.weight(1f)) {
                                    Text(app.name, color = Sys.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(app.tagline, color = Sys.Dim, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                Text(if (installed != null) "Open" else "Install", color = if (installed != null) Sys.Text else Sys.Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        Text("Install opens the app's page in the Novrin Store.", color = Sys.Dim, fontSize = 13.sp)
    }
}

/** The Novrin apps on the home page: one tap opens or installs. */
@Composable
fun NovrinAppsStrip(vm: LauncherViewModel) {
    val ctx = LocalContext.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cols = (maxWidth.value / 92f).toInt().coerceIn(4, NovrinApps.ALL.size)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            NovrinApps.ALL.chunked(cols).forEach { row ->
                Row {
                    row.forEach { app ->
                        val installed = vm.apps.firstOrNull { it.packageName == app.pkg }
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button) { openNovrin(ctx, vm, app) }.padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            NovrinAppIcon(app, installed, 52)
                            Text(app.name.removePrefix("Novrin "), color = Sys.Text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                            if (installed == null) Text("Install", color = Sys.Cyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    repeat(cols - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
}
