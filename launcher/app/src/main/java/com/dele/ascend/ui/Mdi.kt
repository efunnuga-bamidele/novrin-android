package com.dele.ascend.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dele.ascend.home.HaEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The icons Home Assistant uses, so any icon you pick on your dashboard shows here too. Read from the app, never from the internet. */
object Mdi {
    private val paths = mutableStateMapOf<String, Path>()
    @Volatile private var lines: Map<String, String>? = null

    fun get(name: String): Path? = paths[name]

    suspend fun load(ctx: Context, name: String) {
        if (name in paths) return
        val path = withContext(Dispatchers.IO) {
            val all = lines ?: synchronized(this@Mdi) {
                lines ?: runCatching { ctx.assets.open("mdi.txt").bufferedReader().useLines { l -> l.associate { it.substringBefore(' ') to it.substringAfter(' ') } } }.getOrDefault(emptyMap()).also { lines = it }
            }
            (all[name] ?: all["help-circle-outline"])?.let { runCatching { PathParser().parsePathString(it).toPath() }.getOrNull() }
        }
        if (path != null) paths[name] = path
    }

    /** The icon Home Assistant would show when you didn't pick one. */
    fun of(e: HaEntity?): String {
        e ?: return "help-circle-outline"
        e.text("icon")?.let { return it.removePrefix("mdi:") }
        val on = e.isOn
        return when (e.domain) {
            "light" -> "lightbulb"; "switch" -> if (e.kind == "outlet") "power-socket-uk" else "toggle-switch-variant"; "fan" -> "fan"; "climate" -> "thermostat"
            "input_boolean" -> "toggle-switch-outline"; "lock" -> if (on) "lock-open-variant" else "lock"; "camera" -> "cctv"; "media_player" -> if (e.kind == "tv") "television" else "speaker"
            "cover" -> when (e.kind) { "garage" -> if (on) "garage-open" else "garage"; "door", "gate" -> if (on) "door-open" else "door-closed"; else -> if (on) "blinds-open" else "blinds" }
            "alarm_control_panel" -> "shield-home"; "script" -> "script-text"; "button" -> "gesture-tap-button"; "scene" -> "palette"; "remote" -> "remote"; "person" -> "account"; "sun" -> "white-balance-sunny"
            "weather" -> weather(e.state)
            "binary_sensor" -> when (e.kind) {
                "door", "opening" -> if (on) "door-open" else "door-closed"; "window" -> if (on) "window-open" else "window-closed"; "garage_door" -> if (on) "garage-open" else "garage"
                "motion" -> if (on) "motion-sensor" else "motion-sensor-off"; "occupancy", "presence" -> if (on) "home" else "home-outline"; "moisture" -> if (on) "water" else "water-off"
                "smoke" -> "smoke-detector"; "lock" -> if (on) "lock-open" else "lock"; else -> if (on) "alert-circle" else "check-circle-outline"
            }
            "sensor" -> when (e.kind) {
                "temperature" -> "thermometer"; "humidity" -> "water-percent"; "power" -> "flash"; "energy" -> "lightning-bolt"; "battery" -> "battery"; "illuminance" -> "brightness-5"
                "carbon_dioxide" -> "molecule-co2"; "water" -> "water"; "gas" -> "meter-gas"; "voltage", "current" -> "sine-wave"; "timestamp" -> "clock"; "signal_strength" -> "wifi"; else -> "eye"
            }
            else -> "bookmark"
        }
    }

    fun weather(state: String) = when (state) {
        "clear-night" -> "weather-night"; "cloudy" -> "weather-cloudy"; "fog" -> "weather-fog"; "hail" -> "weather-hail"; "lightning" -> "weather-lightning"; "lightning-rainy" -> "weather-lightning-rainy"
        "partlycloudy" -> "weather-partly-cloudy"; "pouring" -> "weather-pouring"; "rainy" -> "weather-rainy"; "snowy" -> "weather-snowy"; "snowy-rainy" -> "weather-snowy-rainy"; "sunny" -> "weather-sunny"
        "windy", "windy-variant" -> "weather-windy"; else -> "weather-cloudy-alert"
    }
}

@Composable
fun MdiIcon(name: String, color: Color, size: Dp = 22.dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val plain = name.removePrefix("mdi:")
    LaunchedEffect(plain) { Mdi.load(ctx, plain) }
    val path = Mdi.get(plain)
    Canvas(modifier.size(size)) {
        if (path != null) scale(this.size.width / 24f, this.size.height / 24f, Offset.Zero) { drawPath(path, color) }
    }
}
