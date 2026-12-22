package com.dele.ascend.home

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/** One thing in Home Assistant, as it is right now. */
data class HaEntity(val id: String, val state: String, val attributes: JSONObject, /** When it last changed, in milliseconds; 0 when unknown. */ val changed: Long = 0) {
    val domain: String get() = id.substringBefore('.')
    val name: String get() = text("friendly_name") ?: id.substringAfter('.').replace('_', ' ').replaceFirstChar { it.uppercase() }
    val kind: String get() = text("device_class") ?: ""
    val available: Boolean get() = state != "unavailable"
    val isOn: Boolean get() = when (domain) {
        "cover" -> state == "open" || state == "opening"
        "lock" -> state == "unlocked" || state == "open" || state == "unlocking"
        "climate" -> available && state != "off" && state != "unknown"
        "media_player" -> state == "playing"
        else -> state == "on"
    }

    fun text(key: String): String? = if (attributes.isNull(key)) null else attributes.optString(key).ifBlank { null }
    fun number(key: String): Double? = attributes.optDouble(key).takeIf { it.isFinite() }
    fun list(key: String): List<String> = attributes.optJSONArray(key).strings()

    companion object {
        fun of(o: JSONObject): HaEntity? {
            val id = o.optString("entity_id").takeIf { '.' in it } ?: return null
            val changed = runCatching { java.time.OffsetDateTime.parse(o.optString("last_changed")).toInstant().toEpochMilli() }.getOrDefault(0L)
            return HaEntity(id, o.optString("state", "unknown"), o.optJSONObject("attributes") ?: JSONObject(), changed)
        }
    }
}

internal fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { optString(it) }.filter { it.isNotBlank() }
internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

/** Which room each thing is in, from Home Assistant's own list of areas. */
data class HaRegistry(
    val areas: Map<String, String> = emptyMap(),
    val entityArea: Map<String, String> = emptyMap(),
    /** Hidden by you, or only there for set-up and fault finding. */
    val hidden: Set<String> = emptySet(),
) {
    companion object {
        fun of(areas: JSONArray?, devices: JSONArray?, entities: JSONObject?): HaRegistry {
            val names = areas.objects().associate { it.optString("area_id") to it.optString("name") }.filterKeys { it.isNotBlank() }
            fun JSONObject.id(k: String) = if (isNull(k)) null else optString(k).ifBlank { null }
            val deviceArea = devices.objects().mapNotNull { d -> d.id("area_id")?.let { d.optString("id") to it } }.toMap()
            val list = entities?.optJSONArray("entities").objects()
            return HaRegistry(
                names,
                list.mapNotNull { e -> (e.id("ai") ?: e.id("di")?.let { deviceArea[it] })?.let { e.optString("ei") to it } }.toMap(),
                list.filter { it.optBoolean("hb") || !it.isNull("ec") }.map { it.optString("ei") }.toSet(),
            )
        }
    }
}

data class HaRoom(val name: String, val entities: List<String>)

/** What to ask Home Assistant to do. When [question] is set it must be answered with yes first. */
data class HaAction(val domain: String, val service: String, val entity: String, val data: Map<String, Any> = emptyMap(), val question: String? = null,
    /** Everything it acts on, when that is more than [entity]. */ val target: Map<String, Any>? = null)

object HaModel {
    const val OTHER_ROOM = "Other devices"

    private val WEATHER = mapOf("clear-night" to "Clear, night", "partlycloudy" to "Partly cloudy", "lightning-rainy" to "Thunder and rain", "snowy-rainy" to "Sleet",
        "windy-variant" to "Windy", "pouring" to "Heavy rain", "rainy" to "Rain", "snowy" to "Snow", "lightning" to "Thunder", "fog" to "Fog", "hail" to "Hail")

    private val ORDER = listOf("alarm_control_panel", "lock", "climate", "light", "switch", "input_boolean", "fan", "cover", "media_player", "camera", "script", "button", "binary_sensor", "sensor")
    private val SENSORS = setOf("temperature", "humidity", "power", "carbon_dioxide", "pm25", "volatile_organic_compounds", "illuminance", "gas", "water")
    private val DETECTORS = setOf("door", "window", "garage_door", "opening", "lock", "motion", "occupancy", "presence", "smoke", "gas", "carbon_monoxide", "moisture", "tamper", "safety")
    /** Covers that only let light in or out. Anything else might be a way into the house. */
    private val SOFT_COVERS = setOf("blind", "curtain", "shade", "shutter", "awning")
    /** Matched inside words too ("Frontdoor"). Asking once too often is fine; not asking is not. */
    private val WAY_IN = Regex("(?<!\\bin)(?<!\\bout)door|gate|garage|(?<!\\bc)(?<!\\bb)lock|alarm|disarm|latch|bolt|entry|entrance", RegexOption.IGNORE_CASE)

    fun shown(e: HaEntity): Boolean = when (e.domain) {
        "sensor" -> e.kind in SENSORS
        "binary_sensor" -> e.kind in DETECTORS
        else -> e.domain in ORDER
    }

    fun rooms(entities: Collection<HaEntity>, registry: HaRegistry): List<HaRoom> {
        val order = compareBy<HaEntity>({ ORDER.indexOf(it.domain) }, { it.name.lowercase() })
        val byRoom = entities.filter { shown(it) && it.id !in registry.hidden }
            .groupBy { registry.areas[registry.entityArea[it.id]] ?: OTHER_ROOM }
        return byRoom.map { (name, list) -> HaRoom(name, list.sortedWith(order).map { it.id }) }
            .sortedWith(compareBy({ it.name == OTHER_ROOM }, { it.name.lowercase() }))
    }

    fun scenes(entities: Collection<HaEntity>, registry: HaRegistry): List<HaEntity> =
        entities.filter { it.domain == "scene" && it.id !in registry.hidden }.sortedBy { it.name.lowercase() }

    internal fun soundsLikeWayIn(text: String) = WAY_IN.containsMatchIn(text.replace('_', ' '))

    /** Known, and safe to switch without asking. */
    internal fun harmless(id: String, find: (String) -> HaEntity?): Boolean {
        val e = find(id) ?: return false
        return when (e.domain) {
            "light", "fan", "media_player", "camera" -> true
            "switch", "input_boolean", "remote" -> !soundsLikeWayIn(e)
            else -> false
        }
    }

    internal fun softCover(e: HaEntity) = e.kind in SOFT_COVERS && !soundsLikeWayIn(e)
    private fun soundsLikeWayIn(e: HaEntity) = WAY_IN.containsMatchIn(e.name) || WAY_IN.containsMatchIn(e.id.substringAfter('.').replace('_', ' '))

    /** What one tap does. Null when there is nothing to switch (a sensor), or it can't be reached. */
    fun tap(e: HaEntity, find: (String) -> HaEntity? = { null }): HaAction? {
        if (!e.available) return null
        val on = e.isOn
        return when (e.domain) {
            "light", "fan" -> HaAction(e.domain, if (on) "turn_off" else "turn_on", e.id)
            "switch", "input_boolean" -> HaAction(e.domain, if (on) "turn_off" else "turn_on", e.id,
                question = switchQuestion(e))
            "cover" -> HaAction("cover", if (on) "close_cover" else "open_cover", e.id, question = coverQuestion(e, if (on) "Close" else "Open"))
            "lock" -> HaAction("lock", if (on) "lock" else "unlock", e.id, question = "${if (on) "Lock" else "Unlock"} ${e.name}?")
            "media_player" -> HaAction("media_player", "media_play_pause", e.id)
            // A scene lists what it changes, so only ask when a lock, a door or an alarm is among it.
            "scene" -> HaAction("scene", "turn_on", e.id, question = if (!sceneIsHarmless(e, find)) if (e.list("entity_id").isEmpty()) "Run ${e.name}?" else "Run ${e.name}? It may change a lock, a door or an alarm." else null)
            // What a script or button does can't be seen from here, so it is always asked.
            "script" -> HaAction("script", "turn_on", e.id, question = "Run ${e.name}?")
            "button" -> HaAction("button", "press", e.id, question = "Press ${e.name}?")
            else -> null
        }
    }

    private fun coverQuestion(e: HaEntity, verb: String) = if (softCover(e)) null else "$verb ${e.name}?"

    private fun switchQuestion(e: HaEntity) = if (soundsLikeWayIn(e)) "Switch ${e.name} ${if (e.isOn) "off" else "on"}?" else null

    /** Only when everything in it is known and none of it would ask by itself. Scenes from another hub don't say what they change. */
    private fun sceneIsHarmless(e: HaEntity, find: (String) -> HaEntity?): Boolean {
        val touched = e.list("entity_id")
        return touched.isNotEmpty() && !soundsLikeWayIn(e) && touched.all { id ->
            when (id.substringBefore('.')) {
                "light", "fan", "media_player", "climate" -> true
                "switch", "input_boolean" -> find(id)?.let { switchQuestion(it) == null } ?: false
                "cover" -> find(id)?.let { coverQuestion(it, "Move") == null } ?: false
                else -> false
            }
        }
    }

    fun stopCover(e: HaEntity) = HaAction("cover", "stop_cover", e.id)

    fun canDim(e: HaEntity) = e.domain == "light" && e.list("supported_color_modes").any { it != "onoff" }
    fun brightness(e: HaEntity): Int = ((e.number("brightness") ?: 0.0) / 255 * 100).roundToInt()
    fun dim(e: HaEntity, percent: Int) =
        if (percent <= 0) HaAction("light", "turn_off", e.id) else HaAction("light", "turn_on", e.id, mapOf("brightness_pct" to percent.coerceAtMost(100)))

    /** One step warmer or cooler, inside the thermostat's own limits. */
    fun warmer(e: HaEntity, steps: Int): HaAction? {
        val now = e.number("temperature") ?: return null
        val step = e.number("target_temp_step")?.takeIf { it > 0 } ?: 0.5
        val want = (now + steps * step).coerceIn(e.number("min_temp") ?: 7.0, e.number("max_temp") ?: 35.0)
        return if (e.available && want != now) HaAction("climate", "set_temperature", e.id, mapOf("temperature" to want)) else null
    }
    fun climateMode(e: HaEntity, mode: String) = HaAction("climate", "set_hvac_mode", e.id, mapOf("hvac_mode" to mode))

    /** Arming and disarming always ask. An alarm with a code is left to Home Assistant's own app. */
    fun alarmNeedsCode(e: HaEntity) = e.text("code_format") != null
    fun alarm(e: HaEntity, service: String): HaAction = HaAction("alarm_control_panel", service, e.id, question = when (service) {
        "alarm_disarm" -> "Turn ${e.name} off?"
        "alarm_arm_away" -> "Turn ${e.name} on, with nobody home?"
        else -> "Turn ${e.name} on, with people at home?"
    })

    /** The state in plain words. */
    fun describe(e: HaEntity): String {
        if (!e.available) return "Not reachable"
        if (e.state == "unknown" && e.domain !in setOf("scene", "button")) return "Unknown"
        return when (e.domain) {
            "light" -> if (e.isOn) if (canDim(e) && e.number("brightness") != null) "On · ${brightness(e)}%" else "On" else "Off"
            "climate" -> listOfNotNull(e.number("current_temperature")?.let { "Now ${number(it)}°" }, plain(e.text("hvac_action") ?: e.state)).joinToString(" · ")
            "sensor" -> (e.state.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { if (e.kind == "energy" && it < 100) "%.2f".format(java.util.Locale.UK, it) else number(it) } ?: plain(e.state)) + (e.text("unit_of_measurement")?.let { if (it.startsWith("°") || it == "%") it else " $it" } ?: "")
            "binary_sensor" -> detector(e)
            "media_player" -> e.text("media_title") ?: plain(e.state)
            "weather" -> WEATHER[e.state] ?: plain(e.state)
            "camera" -> if (e.state == "idle") "Ready" else plain(e.state)
            "scene" -> "Scene"
            "script" -> if (e.isOn) "Running" else "Script"
            "button" -> "Button"
            "alarm_control_panel" -> when (e.state) {
                "disarmed" -> "Off"; "armed_home" -> "On, people home"; "armed_away" -> "On, nobody home"; "triggered" -> "Alarm!"; else -> plain(e.state)
            }
            else -> plain(e.state)
        }
    }

    private fun detector(e: HaEntity): String {
        val on = e.state == "on"
        return when (e.kind) {
            "door", "window", "garage_door", "opening" -> if (on) "Open" else "Closed"
            "lock" -> if (on) "Unlocked" else "Locked"
            "motion", "occupancy", "presence" -> if (on) "Someone there" else "Clear"
            "moisture" -> if (on) "Wet" else "Dry"
            else -> if (on) "Alert!" else "OK"
        }
    }

    fun number(v: Double): String = if (!v.isFinite()) "–" else if (v == v.roundToInt().toDouble()) "${v.roundToInt()}" else "%.1f".format(java.util.Locale.UK, v)
    private fun plain(s: String) = s.replace('_', ' ').replaceFirstChar { it.uppercase() }
}
