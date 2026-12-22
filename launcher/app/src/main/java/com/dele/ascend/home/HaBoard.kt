package com.dele.ascend.home

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** One card of your Home Assistant dashboard. [width] is set when a stack around it decides how wide it is. */
class HaCard(val json: JSONObject, private val width: Double? = null, private val conditions: List<JSONObject> = emptyList()) {
    val type: String = json.optString("type").ifBlank { if (json.has("entity")) "tile" else "" }
    val entity: String? = json.text("entity")
    val name: String? = json.text("name")
    val icon: String? = json.text("icon")
    val color: String? = json.text("color")
    val features: List<JSONObject> = json.optJSONArray("features").objects()

    /** How many of [total] columns it takes. A plain section has 12. */
    fun columns(total: Int): Int {
        if (width != null) return (total * width).roundToInt().coerceIn(1, total)
        val asked = json.optJSONObject("grid_options")?.opt("columns") ?: json.optJSONObject("layout_options")?.opt("grid_columns")?.let { if (it is Number) it.toInt() * 3 else it }
        return when {
            asked is Number -> asked.toInt().coerceIn(1, total)
            asked == null && type in HALF -> 6.coerceAtMost(total)
            else -> total
        }
    }

    fun visible(find: (String) -> HaEntity?): Boolean = (json.optJSONArray("visibility").objects() + conditions).all { HaBoard.holds(it, entity, find) }

    /** Everything it shows or switches. */
    fun entities(): List<String> = (listOfNotNull(entity) + json.optJSONArray("entities").let { a ->
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it)?.text("entity") ?: a.opt(it) as? String }
    }).distinct()

    private companion object { val HALF = setOf("tile", "button", "sensor", "entity", "light", "thermostat") }
}

class HaSection(val cards: List<HaCard>, val span: Int)

class HaView(val title: String, val path: String, val icon: String?, val header: HaCard?, val badges: List<HaCard>, val sections: List<HaSection>, val maxColumns: Int)

/** Where a new card can go: just after the last card under a heading. */
data class HaSpot(val label: String, val view: Int, val section: Int, val at: Int)

/** What a tap on a card does. */
sealed interface HaTap {
    data class Run(val action: HaAction) : HaTap
    data class Go(val view: String) : HaTap
    data object Info : HaTap
    data object None : HaTap
}

data class HaPoint(val at: Double, val value: Float)

/** Your own Home Assistant dashboard. My Home draws this, so a change made there shows here too. */
class HaBoard(val path: String?, val title: String, val views: List<HaView>, val json: JSONObject) {

    val entities: Set<String> by lazy {
        views.flatMap { v -> v.badges + v.sections.flatMap { it.cards } }.flatMap { it.entities() }.toSet()
    }

    /** The name and icon you gave something on the dashboard. */
    fun cardOf(id: String): HaCard? = views.firstNotNullOfOrNull { v -> v.sections.firstNotNullOfOrNull { s -> s.cards.firstOrNull { it.entity == id && it.type == "tile" } } }

    /** The buttons that turn this camera. */
    fun cameraButtons(id: String): List<HaCard> = views.flatMap { it.sections }.flatMap { it.cards }.filter { c ->
        c.type == "button" && c.json.optJSONObject("tap_action")?.let { a -> service(a).endsWith(".ptz") && id in ids(a.optJSONObject("target")) } == true
    }

    companion object {
        private val JINJA = Regex("""\{[{%]""")

        /** Null when there is nothing in it Novrin can draw, such as a dashboard Home Assistant makes up by itself. */
        fun of(path: String?, title: String, config: JSONObject): HaBoard? {
            val views = config.optJSONArray("views").objects().mapIndexedNotNull { i, v -> view(i, v) }
            return if (views.isEmpty()) null else HaBoard(path, title, views, config)
        }

        private fun view(index: Int, v: JSONObject): HaView? {
            if (v.optBoolean("subview") || v.opt("visible") == false) return null
            val sections = v.optJSONArray("sections").objects().filter { it.has("cards") }.map { s ->
                val shown = s.optJSONArray("visibility").objects()
                HaSection((s.text("title")?.let { listOf(HaCard(JSONObject().put("type", "heading").put("heading", it))) } ?: emptyList()) +
                    s.optJSONArray("cards").objects().flatMap { flat(it, null, shown) }, s.optInt("column_span", 1).coerceIn(1, 4))
            } + v.optJSONArray("cards").objects().map { HaSection(flat(it, null, emptyList()), 1) } // the older kind of page
            val header = v.optJSONObject("header")?.optJSONObject("card")?.let { HaCard(it) }
            val badges = v.optJSONArray("badges").let { a ->
                if (a == null) emptyList() else (0 until a.length()).mapNotNull { i -> a.optJSONObject(i) ?: (a.opt(i) as? String)?.let { JSONObject().put("entity", it) } }
            }.filter { it.has("entity") }.map { HaCard(it) }
            if (sections.all { it.cards.isEmpty() } && badges.isEmpty() && header == null) return null
            return HaView(v.text("title") ?: "Page ${index + 1}", v.text("path") ?: "$index", v.text("icon"), header, badges,
                sections.filter { it.cards.isNotEmpty() }, v.optInt("max_columns", 4).coerceIn(1, 10))
        }

        /** Opens up stacks: their cards lie in the same grid. */
        private fun flat(c: JSONObject, width: Double?, conditions: List<JSONObject>): List<HaCard> {
            val inside = c.optJSONArray("cards").objects()
            val own = conditions + c.optJSONArray("visibility").objects()
            val title = c.text("title")?.let { listOf(HaCard(JSONObject().put("type", "heading").put("heading", it), width, own)) } ?: emptyList()
            return when (c.optString("type")) {
                "vertical-stack" -> title + inside.flatMap { flat(it, width ?: 1.0, own) }
                "horizontal-stack" -> title + inside.flatMap { flat(it, (width ?: 1.0) / inside.size, own) }
                "grid" -> title + inside.flatMap { flat(it, (width ?: 1.0) / c.optInt("columns", 3).coerceAtLeast(1), own) }
                "conditional" -> c.optJSONObject("card")?.let { flat(it, width, own + c.optJSONArray("conditions").objects()) } ?: emptyList()
                else -> listOf(HaCard(c, width, conditions))
            }
        }

        /** Which dashboards to try, best first: one called "my-home", then your own others, then the built-in one. */
        fun order(list: List<JSONObject>): List<Pair<String?, String>> =
            list.filter { it.optString("url_path") != "map" }.map { it.optString("url_path") to it.optString("title") }
                .sortedBy { if (it.first == "my-home") 0 else 1 } + listOf(null to "Home")

        internal fun holds(c: JSONObject, own: String?, find: (String) -> HaEntity?): Boolean {
            val e = (c.text("entity") ?: c.text("entity_id") ?: own)?.let(find)
            fun any(key: String) = c.opt(key).let { if (it is JSONArray) it.strings() else listOf(it.toString()) }
            val inner = c.optJSONArray("conditions").objects()
            return when (c.optString("condition", if (c.has("state") || c.has("state_not")) "state" else "")) {
                "state" -> if (c.has("state")) e?.state in any("state") else e?.state !in any("state_not")
                "numeric_state" -> {
                    val n = e?.state?.toDoubleOrNull()
                    n != null && (c.isNull("above") || n > c.optDouble("above")) && (c.isNull("below") || n < c.optDouble("below"))
                }
                "and" -> inner.all { holds(it, own, find) }
                "or" -> inner.isEmpty() || inner.any { holds(it, own, find) }
                "not" -> inner.none { holds(it, own, find) }
                else -> true // about the screen or the person looking: show it
            }
        }

        // ── Taps ─────────────────────────────────────────────────────

        private fun service(a: JSONObject) = a.text("perform_action") ?: a.text("service") ?: ""
        private fun ids(target: JSONObject?): List<String> = target?.opt("entity_id").let { if (it is JSONArray) it.strings() else listOfNotNull((it as? String)?.ifBlank { null }) }

        /** Your own question on the card. Someone excused from it in Home Assistant is still asked here. */
        private fun ownQuestion(a: JSONObject): String? = when (val c = a.opt("confirmation")) {
            is JSONObject -> c.text("text") ?: "Are you sure?"
            true -> "Are you sure?"
            else -> null
        }

        /** What the card's [key] ("tap_action", "icon_tap_action") does now. A door, lock or alarm always asks first, whatever the card says. */
        fun tap(card: HaCard, key: String, board: HaBoard?, find: (String) -> HaEntity?): HaTap {
            val a = card.json.optJSONObject(key) ?: return if (key == "tap_action") (if (card.entity != null && card.type != "heading") HaTap.Info else HaTap.None)
                else card.entity?.let(find)?.takeIf { it.domain in setOf("light", "switch", "fan", "input_boolean") }?.let { HaModel.tap(it, find) }?.let { HaTap.Run(it) } ?: tap(card, "tap_action", board, find)
            return when (a.optString("action")) {
                "toggle" -> card.entity?.let(find)?.let { HaModel.tap(it, find) }?.let { HaTap.Run(it.copy(question = ownQuestion(a) ?: it.question)) } ?: HaTap.Info
                "perform-action", "call-service" -> {
                    val name = service(a)
                    if ('.' !in name) return HaTap.None
                    val target = a.optJSONObject("target")
                    val data = a.optJSONObject("data") ?: a.optJSONObject("service_data") ?: JSONObject()
                    val label = card.name ?: name.substringAfter('.').replace('_', ' ')
                    val safe = isHarmless(name, target, data, label, find)
                    HaTap.Run(HaAction(name.substringBefore('.'), name.substringAfter('.'), ids(target).firstOrNull().orEmpty(), data.plain(),
                        ownQuestion(a) ?: if (safe) null else "Run $label?", target?.plain() ?: emptyMap()))
                }
                "navigate" -> {
                    val parts = a.optString("navigation_path").substringBefore('?').trim('/').split('/')
                    val v = board?.views?.firstOrNull { it.path == parts.lastOrNull() }
                    if (v != null && parts.first() == (board.path ?: "lovelace")) HaTap.Go(v.path) else HaTap.None
                }
                "none" -> HaTap.None
                else -> HaTap.Info
            }
        }

        private val EVERYDAY = setOf("light", "switch", "fan", "input_boolean", "media_player", "remote", "onvif")
        private val ON_OFF = setOf("turn_on", "turn_off", "toggle")

        /** Only when it names each thing it touches, and none of them could be a way into the house. */
        private fun isHarmless(name: String, target: JSONObject?, data: JSONObject, label: String, find: (String) -> HaEntity?): Boolean {
            val domain = name.substringBefore('.')
            val touched = ids(target)
            if (domain !in EVERYDAY && !(domain == "homeassistant" && name.substringAfter('.') in ON_OFF)) return false
            if (touched.isEmpty() || target!!.keys().asSequence().any { it != "entity_id" }) return false
            if (listOf("entity_id", "area_id", "device_id", "label_id", "floor_id").any { data.has(it) }) return false
            if (HaModel.soundsLikeWayIn(label) || HaModel.soundsLikeWayIn(data.toString())) return false
            return touched.all { HaModel.harmless(it, find) }
        }

        // ── Words ────────────────────────────────────────────────────

        fun ago(ms: Long, now: Long): String? {
            if (ms <= 0) return null
            val min = ((now - ms).coerceAtLeast(0) / 60_000).toInt()
            return when {
                min < 1 -> "just now"
                min < 60 -> "$min min ago"
                min < 60 * 24 -> "${min / 60} h ago"
                min < 60 * 48 -> "yesterday"
                else -> "${min / (60 * 24)} days ago"
            }
        }

        /** The line under a card's name. */
        fun words(card: HaCard, e: HaEntity, now: Long): String {
            val want = card.json.opt("state_content").let { if (it is JSONArray) it.strings() else listOfNotNull(it as? String) }.ifEmpty { listOf("state") }
            return want.mapNotNull { key ->
                when (key) {
                    "state" -> HaModel.describe(e)
                    "last_changed", "last_updated", "last-changed", "last-updated" -> ago(e.changed, now)
                    "name" -> e.name
                    else -> if (!e.available) null else e.number(key)?.let { n -> HaModel.number(n) + (e.text("${key}_unit")?.let { u -> if (u.startsWith("°")) u else " $u" } ?: "") } ?: e.text(key)
                }
            }.joinToString(" · ")
        }

        fun isTemplate(text: String) = JINJA.containsMatchIn(text)

        // ── History ──────────────────────────────────────────────────

        fun history(result: JSONObject?, id: String): List<HaPoint> = result?.optJSONArray(id).objects().mapNotNull { o ->
            val v = o.optString("s").toFloatOrNull()?.takeIf { it.isFinite() } ?: return@mapNotNull null
            HaPoint(o.optDouble("lc").takeIf { it.isFinite() } ?: o.optDouble("lu"), v)
        }

        fun averages(result: JSONObject?, id: String): List<HaPoint> = result?.optJSONArray(id).objects().mapNotNull { o ->
            val v = o.optDouble("mean").takeIf { it.isFinite() } ?: o.optDouble("state").takeIf { it.isFinite() } ?: return@mapNotNull null
            HaPoint(o.optDouble("start") / 1000, v.toFloat())
        }

        /** Fewer points that still show every peak and dip: the lowest and highest of each slice of time, in order. */
        fun thin(points: List<HaPoint>, slices: Int): List<HaPoint> {
            if (points.size <= slices * 2) return points
            val start = points.first().at; val step = (points.last().at - start) / slices
            if (step <= 0) return points.takeLast(1)
            return points.groupBy { ((it.at - start) / step).toInt().coerceAtMost(slices - 1) }.toSortedMap().values
                .flatMap { s -> listOf(s.minBy { it.value }, s.maxBy { it.value }).distinct().sortedBy { it.at } }
        }

        /** Round numbers for the side of a chart. */
        fun ticks(low: Float, high: Float, about: Int = 5): List<Float> {
            val span = (high - low).takeIf { it > 0f } ?: abs(high).coerceAtLeast(1f)
            val raw = span / about
            val ten = Math.pow(10.0, Math.floor(Math.log10(raw.toDouble()))).toFloat()
            val step = ten * when { raw / ten <= 1f -> 1f; raw / ten <= 2f -> 2f; raw / ten <= 5f -> 5f; else -> 10f }
            val first = Math.floor((low / step).toDouble()).toInt(); val last = Math.ceil((high / step).toDouble()).toInt().coerceAtLeast(first + 1)
            return (first..last).map { it * step }
        }

        // ── Layout ───────────────────────────────────────────────────

        /** Puts sections side by side: each goes in the first row that still has room. Gives the places in each row. */
        fun rows(spans: List<Int>, columns: Int): List<List<Int>> {
            val rows = mutableListOf<MutableList<Int>>(); val room = mutableListOf<Int>()
            spans.forEachIndexed { i, s ->
                val span = s.coerceAtMost(columns)
                val r = room.indexOfFirst { it >= span }
                if (r >= 0) { rows[r] += i; room[r] -= span } else { rows += mutableListOf(i); room += columns - span }
            }
            return rows
        }

        /** Cards in reading order; a new line starts when the next one doesn't fit. */
        fun <T> lines(items: List<T>, total: Int, width: (T) -> Int): List<List<T>> {
            val out = mutableListOf<MutableList<T>>(); var left = 0
            items.forEach { c -> val w = width(c); if (out.isEmpty() || w > left) { out += mutableListOf(c); left = total - w } else { out.last() += c; left -= w } }
            return out
        }

        // ── Adding and taking away ───────────────────────────────────

        fun spots(config: JSONObject): List<HaSpot> = config.optJSONArray("views").objects().flatMapIndexed { v, view ->
            val page = view.text("title") ?: "Page ${v + 1}"
            view.optJSONArray("sections").objects().flatMapIndexed { s, section ->
                val cards = section.optJSONArray("cards") ?: return@flatMapIndexed emptyList()
                val heads = (0 until cards.length()).filter { cards.optJSONObject(it)?.optString("type") == "heading" }
                if (heads.isEmpty()) listOf(HaSpot("$page, group ${s + 1}", v, s, cards.length()))
                else heads.mapIndexed { n, h -> HaSpot("${cards.getJSONObject(h).optString("heading")} · $page", v, s, heads.getOrNull(n + 1) ?: cards.length()) }
            }
        }

        /** Things you don't have on the dashboard first, and devices before mere readings, so that something new is easy to find. */
        fun pickOrder(shown: Set<String>): Comparator<HaEntity> = compareBy({ it.id in shown }, { !it.available }, { it.domain == "sensor" || it.domain == "button" }, { it.name.lowercase() })

        fun cardFor(e: HaEntity, name: String): JSONObject {
            val card = JSONObject().put("type", if (e.domain == "camera") "picture-entity" else "tile").put("entity", e.id)
            if (name.isNotBlank() && name.trim() != e.name) card.put("name", name.trim())
            when (e.domain) {
                "camera" -> card.put("camera_view", "auto").put("show_state", false).put("show_name", false)
                "light", "switch", "fan", "input_boolean" -> card.put("tap_action", JSONObject().put("action", "toggle")).put("state_content", JSONArray(listOf("state", "last_changed")))
                "media_player" -> card.put("features", JSONArray(listOf(JSONObject().put("type", "media-player-playback"), JSONObject().put("type", "media-player-volume-slider"))))
                "sensor" -> if (e.text("state_class") != null) card.put("features", JSONArray(listOf(JSONObject().put("type", "trend-graph").put("hours_to_show", 24))))
            }
            return card.put("grid_options", JSONObject().put("columns", if (e.domain == "camera" || e.domain == "media_player") 12 else 6))
        }

        /** Adds [card] to [config]. False when the place is gone, because the dashboard was changed meanwhile. */
        fun add(config: JSONObject, spot: HaSpot, card: JSONObject): Boolean {
            if (spot !in spots(config)) return false
            insert(config.getJSONArray("views").getJSONObject(spot.view).getJSONArray("sections").getJSONObject(spot.section), spot.at, card)
            return true
        }

        /** Adds a new group called [heading] at the end of a page, with [card] in it. */
        fun addGroup(config: JSONObject, view: Int, heading: String, card: JSONObject): Boolean {
            val sections = config.optJSONArray("views")?.optJSONObject(view)?.optJSONArray("sections") ?: return false
            sections.put(JSONObject().put("type", "grid").put("cards", JSONArray(listOf(
                JSONObject().put("type", "heading").put("heading", heading.trim()).put("heading_style", "title"), card))))
            return true
        }

        private fun insert(section: JSONObject, at: Int, card: JSONObject) {
            val old = section.getJSONArray("cards")
            val all = (0 until old.length()).map { old.get(it) }.toMutableList().apply { add(at, card) }
            section.put("cards", JSONArray(all))
        }

        /** Takes the first card exactly like [card] off the dashboard. The device itself stays in Home Assistant. */
        fun remove(config: JSONObject, card: JSONObject): Boolean {
            val want = card.plain()
            config.optJSONArray("views").objects().flatMap { it.optJSONArray("sections").objects() }.forEach { s ->
                val cards = s.optJSONArray("cards") ?: return@forEach
                val i = (0 until cards.length()).firstOrNull { cards.optJSONObject(it)?.plain() == want } ?: return@forEach
                s.put("cards", JSONArray((0 until cards.length()).filter { it != i }.map { cards.get(it) }))
                return true
            }
            return false
        }

        // ── Media ────────────────────────────────────────────────────

        /** The playback buttons it offers. One with no action is shown greyed out. */
        fun playback(e: HaEntity): List<Triple<String, String, HaAction?>> {
            val can = e.number("supported_features")?.toInt() ?: 0
            fun b(bit: Int, icon: String, label: String, service: String) = if (can and bit == 0) null else Triple(icon, label, if (e.available) HaAction("media_player", service, e.id) else null)
            val off = e.state == "off" || e.state == "standby"
            return listOfNotNull(
                if (off) b(128, "power", "Turn on", "turn_on") else b(256, "power", "Turn off", "turn_off"),
                b(16, "skip-previous", "Previous", "media_previous_track").takeIf { !off },
                b(1 or 16384, if (e.state == "playing") "pause" else "play", if (e.state == "playing") "Pause" else "Play", "media_play_pause").takeIf { !off },
                b(32, "skip-next", "Next", "media_next_track").takeIf { !off })
        }
        fun volume(e: HaEntity, level: Float) = HaAction("media_player", "volume_set", e.id, mapOf("volume_level" to String.format(Locale.UK, "%.2f", level).toDouble()))
    }
}

internal fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).ifBlank { null }

/** Plain lists and maps, so two of them can be compared. */
internal fun JSONObject.plain(): Map<String, Any> = keys().asSequence().associateWith { plainValue(get(it)) }
private fun plainValue(v: Any): Any = when (v) {
    is JSONObject -> v.plain()
    is JSONArray -> (0 until v.length()).map { plainValue(v.get(it)) }
    is Number -> v.toDouble().let { d -> if (d == Math.rint(d) && abs(d) < 1e15) d.toLong() else d }
    JSONObject.NULL -> "null"
    else -> v
}
