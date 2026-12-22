package com.dele.ascend.ui

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.dele.ascend.home.HaCard
import com.dele.ascend.home.HaEntity
import com.dele.ascend.home.HaModel
import com.dele.ascend.home.HomeAssistant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Counts how often the screen came in front; 0 while it is hidden, so that a camera never runs unseen. Compose stops drawing
 * when the screen goes, so [onHide] is called straight away rather than left to the next drawing.
 */
@Composable
private fun inFront(onHide: () -> Unit): Int {
    val ctx = LocalContext.current
    val owner = remember(ctx) { generateSequence(ctx) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<LifecycleOwner>().firstOrNull() } ?: return 1
    val hide by rememberUpdatedState(onHide)
    val count = remember { intArrayOf(1) }
    var front by remember { mutableIntStateOf(if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) 1 else 0) }
    DisposableEffect(owner) {
        val watch = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) { front = 0; hide() } else if (event == Lifecycle.Event.ON_START && front == 0) front = ++count[0]
        }
        owner.lifecycle.addObserver(watch); onDispose { owner.lifecycle.removeObserver(watch) }
    }
    return front
}

/** A camera: a fresh picture every ten seconds, or live video when [live]. The picture stays until the video plays, and comes back when it stops. */
@Composable
fun CameraView(e: HaEntity, live: Boolean, modifier: Modifier = Modifier, sound: Boolean = false) {
    var picture by remember(e.id) { mutableStateOf<ImageBitmap?>(null) }
    var playing by remember(e.id) { mutableStateOf(false) }
    var missed by remember(e.id) { mutableStateOf(false) }
    val end = remember { object { var video: () -> Unit = {}; var hidden = false } }
    val front = inFront { end.hidden = true; end.video(); playing = false }
    if (front > 0) end.hidden = false
    val session = HomeAssistant.session
    var attempt by remember(e.id, front, session) { mutableIntStateOf(0) }
    val address by rememberUpdatedState(e.text("entity_picture"))
    LaunchedEffect(e.id, front, playing, session) {
        while (front > 0 && !end.hidden && !playing) {
            val bytes = address?.let { HomeAssistant.picture(it) }
            val next = bytes?.let { withContext(Dispatchers.Default) { decode(it) } }
            if (next != null) picture = next
            missed = next == null
            delay(if (next == null) 5_000 else if (live) 500 else 10_000)
        }
    }
    Box(modifier.background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
        picture?.let { Image(it, "Picture from ${e.name}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        if (live && front > 0 && HomeAssistant.live && attempt < 4) key(attempt, session, front) {
            DisposableEffect(Unit) { onDispose { playing = false } }
            LiveVideo(e.id, sound, Modifier.fillMaxSize(), { end.video = it }, onPlaying = { playing = true }, onLost = { playing = false; attempt++ })
        }
        if (picture == null && !playing) Text(if (missed) "The camera isn't answering. Novrin keeps trying." else "Opening the camera…", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
        if (live && (picture != null || playing)) Row(Modifier.align(Alignment.TopEnd).padding(10.dp).clip(RoundedCornerShape(9.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 9.dp, vertical = 4.dp)) {
            Text(if (playing) "Live" else "Still pictures", color = if (playing) Color(0xFF8CF29A) else Color.White, fontSize = 12.sp)
        }
    }
}

private fun decode(bytes: ByteArray): ImageBitmap? = runCatching {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) }
    var by = 1; while (size.outWidth / by > 2600) by *= 2
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = by })?.asImageBitmap()
}.getOrNull()

/** Plays the video. The page is Novrin's own and may load nothing: the video comes straight from Home Assistant, set up over Novrin's connection. */
private const val PLAYER = """<!doctype html><body style="margin:0;background:transparent;overflow:hidden"><video id="v" autoplay playsinline muted style="position:fixed;inset:0;width:100%;height:100%;object-fit:contain"></video><script>
const v=document.getElementById('v'),pc=new RTCPeerConnection(),ms=new MediaStream();let ready=Promise.resolve(),lost=false;
const gone=()=>{if(!lost){lost=true;N.lost()}};
pc.addTransceiver('video',{direction:'recvonly'});pc.addTransceiver('audio',{direction:'recvonly'});
pc.ontrack=e=>{ms.addTrack(e.track);v.srcObject=ms;v.play().catch(()=>{})};
pc.onconnectionstatechange=()=>{if(['failed','disconnected','closed'].includes(pc.connectionState))gone()};
v.requestVideoFrameCallback(()=>N.playing()); // the first real picture, not just sound
function answer(s){ready=pc.setRemoteDescription({type:'answer',sdp:s}).catch(gone)}
function candidate(c){ready.then(()=>pc.addIceCandidate(c)).catch(()=>{})}
function sound(on){v.muted=!on}
(async()=>{await pc.setLocalDescription(await pc.createOffer());
await new Promise(r=>{if(pc.iceGatheringState==='complete')r();pc.onicegatheringstatechange=()=>{if(pc.iceGatheringState==='complete')r()};setTimeout(r,1500)});
N.offer(pc.localDescription.sdp)})().catch(gone);
</script></body>"""

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
private fun LiveVideo(id: String, sound: Boolean, modifier: Modifier, stopper: (() -> Unit) -> Unit, onPlaying: () -> Unit, onLost: () -> Unit) {
    val tellPlaying by rememberUpdatedState(onPlaying)
    val tellLost by rememberUpdatedState(onLost)
    var started by remember { mutableStateOf(false) }
    val hold = remember { object { var stop: () -> Unit = {}; var web: WebView? = null; var over = false
        /** Ends picture, sound and connection at once. */
        fun end() { if (over) return; over = true; stop(); web?.run { evaluateJavascript("pc.close()", null); onPause(); loadUrl("about:blank") } }
    } }
    LaunchedEffect(Unit) { delay(15_000); if (!started && !hold.over) tellLost() }
    LaunchedEffect(sound, started) { if (started) hold.web?.evaluateJavascript("sound($sound)", null) }
    DisposableEffect(Unit) { stopper(hold::end); onDispose { hold.end() } }
    AndroidView(modifier = modifier, factory = { ctx ->
        WebView(ctx).apply {
            hold.web = this
            // Without a size of its own a page counts as having no height, and the video would be invisible.
            layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            settings.javaScriptEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.blockNetworkLoads = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            isClickable = false; isFocusable = false
            webViewClient = WebViewClient()
            val main = Handler(Looper.getMainLooper())
            fun later(f: () -> Unit) { main.post { if (!hold.over) f() } }
            addJavascriptInterface(object {
                @JavascriptInterface fun playing() = later { started = true; tellPlaying() }
                @JavascriptInterface fun lost() = later { tellLost() }
                @JavascriptInterface fun offer(sdp: String) = later {
                    hold.stop = HomeAssistant.subscribe(JSONObject().put("type", "camera/webrtc/offer").put("entity_id", id).put("offer", sdp), refused = { if (!hold.over) tellLost() }) { m ->
                        if (hold.over) return@subscribe
                        when (m.optString("type")) {
                            "answer" -> evaluateJavascript("answer(${JSONObject.quote(m.optString("answer"))})", null)
                            "candidate" -> m.optJSONObject("candidate")?.let { evaluateJavascript("candidate($it)", null) }
                            "error" -> tellLost()
                        }
                    }
                }
            }, "N")
            loadDataWithBaseURL(null, PLAYER, "text/html", "utf-8", null)
        }
    }, onRelease = { it.destroy() })
}

/** The camera card on a page. */
@Composable
fun CameraCard(card: HaCard, e: HaEntity?, covered: Boolean, onOpen: (HaEntity) -> Unit) {
    if (e == null) { Missing(card); return }
    val live = card.json.optString("camera_view") == "live"
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).glassPanel(RoundCard)) {
        // The full screen shows it now: one video is enough.
        if (!covered) CameraView(e, live, Modifier.fillMaxSize())
        // Above the video, which would otherwise swallow the tap.
        Box(Modifier.fillMaxSize().tapTo("Open ${card.name ?: e.name} full screen") { onOpen(e) })
        if (card.json.optBoolean("show_name", true)) Text(card.name ?: e.name, color = Color.White, fontSize = 13.sp,
            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp).clip(RoundedCornerShape(9.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 9.dp, vertical = 4.dp))
    }
}

/** The camera over the whole screen: live, with sound if you want it and the buttons that turn it. */
@Composable
fun CameraFull(id: String, onClose: () -> Unit) {
    val e = HomeAssistant.entities[id] ?: return
    val run = rememberRunner()
    var sound by remember { mutableStateOf(false) }
    // Read here: inside the window below, Android reports no bars at all.
    val bars = androidx.compose.foundation.layout.WindowInsets.systemBars.asPaddingValues()
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            CameraView(e, true, Modifier.fillMaxSize().padding(bars), sound)
            Row(Modifier.align(Alignment.TopStart).padding(bars).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RoundMdi("close", "Close the camera", 56.dp, onClose)
                RoundMdi(if (sound) "volume-high" else "volume-off", if (sound) "Turn the sound off" else "Turn the sound on", 56.dp) { sound = !sound }
            }
            val turn = HomeAssistant.board?.cameraButtons(id).orEmpty()
            if (turn.isNotEmpty() && HaModel.describe(e) != "Not reachable") Row(Modifier.align(Alignment.BottomCenter).padding(bars).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                turn.forEach { c -> RoundMdi(c.icon ?: "pan", c.name ?: "Turn", 60.dp) { tapCard(c, "tap_action", run) } }
            }
        }
    }
}
