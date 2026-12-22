package com.dele.ascend.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dele.ascend.LauncherViewModel
import com.dele.ascend.home.HaBoard
import com.dele.ascend.home.HaEntity
import com.dele.ascend.home.HaModel
import com.dele.ascend.home.HaSpot
import com.dele.ascend.home.HaView
import com.dele.ascend.home.HomeAssistant

/** Adds a device to My Home: pick it, pick where it goes. It is saved in Home Assistant, so it shows on every screen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddWindow(board: HaBoard, view: HaView?, vm: LauncherViewModel, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var search by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<HaEntity?>(null) }
    var name by remember { mutableStateOf("") }
    var spot by remember { mutableStateOf<HaSpot?>(null) }
    var group by remember { mutableStateOf("") }
    var newGroup by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    val spots = remember(board) { HaBoard.spots(board.json) }
    val page = (0 until (board.json.optJSONArray("views")?.length() ?: 0)).firstOrNull { board.json.getJSONArray("views").optJSONObject(it)?.optString("path") == view?.path } ?: 0

    fun add() {
        val e = picked ?: return
        val card = HaBoard.cardFor(e, name); val at = spot; val title = group
        busy = true; problem = ""
        HomeAssistant.edit({ config -> if (newGroup) HaBoard.addGroup(config, page, title, card) else at != null && HaBoard.add(config, at, card) }) { wrong ->
            busy = false
            if (wrong == null) { vm.systemMessage = "${name.ifBlank { e.name }} is on My Home"; onClose() } else problem = wrong
        }
    }

    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.padding(20.dp).widthIn(max = 640.dp).fillMaxHeight(0.92f).imePadding().clip(RoundedCornerShape(26.dp)).background(Sys.Popup).padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (picked == null) "Add to My Home" else "Where should it go?", color = Sys.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Text(picked?.name ?: "Pick a device. Those not on My Home yet come first.", color = Sys.Dim, fontSize = 14.sp)
                }
                GlassButton(if (picked == null) "Close" else "Back") { if (picked == null) onClose() else { picked = null; problem = "" } }
            }
            val e = picked
            if (e == null) {
                Field("Search your devices", search, { search = it }, KeyboardType.Text) {}
                val all = HomeAssistant.pickable().filter { search.isBlank() || it.name.contains(search.trim(), true) || it.id.contains(search.trim(), true) }
                    .sortedWith(HaBoard.pickOrder(board.entities))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(all, key = { it.id }) { d ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(14.dp)).background(Sys.Text.copy(alpha = 0.07f)).clickable(role = Role.Button) { picked = d; name = d.name; spot = null; newGroup = false }
                            .padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            MdiIcon(Mdi.of(d), Sys.Text, 24.dp)
                            Column(Modifier.weight(1f)) {
                                Text(d.name, color = Sys.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(HaModel.describe(d), color = Sys.Dim, fontSize = 13.sp, maxLines = 1)
                            }
                            Text(if (d.id in board.entities) "Already shown" else "Add", color = if (d.id in board.entities) Sys.Dim else Sys.Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (all.isEmpty()) item { Text("Nothing found.", color = Sys.Dim, fontSize = 15.sp, modifier = Modifier.padding(12.dp)) }
                }
                Text("Bought something new? Connect it to Home Assistant first, then it appears in this list.", color = Sys.Dim, fontSize = 13.sp)
                GlassButton("Connect a new device") {
                    // Home Assistant's own app when it is there, otherwise its page in the browser.
                    val app = Intent(Intent.ACTION_VIEW, Uri.parse("homeassistant://navigate/config/integrations/dashboard")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { ctx.startActivity(app) }.onFailure {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(HomeAssistant.address + "/config/integrations/dashboard")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            .onFailure { vm.systemMessage = "Open Home Assistant to connect a new device" }
                    }
                }
            } else {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Name", color = Sys.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Field("Name", name, { name = it }, KeyboardType.Text) {}
                    Text("Group", color = Sys.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        spots.forEach { s -> Chip(s.label, highlight = !newGroup && s == spot) { spot = s; newGroup = false } }
                        Chip("+ New group", highlight = newGroup) { newGroup = true }
                    }
                    if (newGroup) Field("Name of the new group, for example Garden", group, { group = it }, KeyboardType.Text) {}
                }
                if (problem.isNotEmpty()) Text(problem, color = androidx.compose.ui.graphics.Color(0xFFFFC857), fontSize = 14.sp)
                val ready = !busy && (if (newGroup) group.isNotBlank() else spot != null)
                Text("It is saved on your Home Assistant dashboard, so it shows on every screen.", color = Sys.Dim, fontSize = 13.sp)
                Box(Modifier.align(Alignment.End)) { GoButton("plus", if (busy) "Wait…" else "Add", 72.dp, enabled = ready) { add() } }
            }
        }
    }
}
