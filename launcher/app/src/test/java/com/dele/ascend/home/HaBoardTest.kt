package com.dele.ascend.home

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HaBoardTest {
    private val config = """{"title":"x","views":[
        {"title":"Home","path":"home","icon":"mdi:home","type":"sections","max_columns":4,"header":{"card":{"type":"markdown","content":"# {{ 1 }}"}},
         "badges":[{"type":"entity","entity":"sensor.power","name":"Power now"},"sensor.t"],
         "sections":[
          {"type":"grid","cards":[{"type":"heading","heading":"Lounge"},
            {"type":"tile","entity":"switch.heater","name":"Heater","grid_options":{"columns":6,"rows":1},"tap_action":{"action":"toggle","confirmation":{"text":"Is someone there?"}}},
            {"type":"tile","entity":"switch.lamp","tap_action":{"action":"toggle"}},
            {"type":"heading","heading":"Dining"},
            {"type":"tile","entity":"switch.dining","grid_options":{"columns":12}}]},
          {"type":"grid","column_span":2,"cards":[{"type":"history-graph","entities":[{"entity":"sensor.power","name":"All"}],"grid_options":{"columns":"full"}},
            {"type":"horizontal-stack","cards":[{"type":"button","name":"A"},{"type":"button","name":"B"}]},
            {"type":"tile","entity":"switch.lamp","visibility":[{"condition":"state","entity":"switch.lamp","state":"on"}]}]}]},
        {"title":"Camera","path":"camera","sections":[{"cards":[{"type":"picture-entity","entity":"camera.hall"},
            {"type":"button","name":"Left","tap_action":{"action":"perform-action","perform_action":"onvif.ptz","target":{"entity_id":"camera.hall"},"data":{"pan":"LEFT","speed":0.5}}}]}]},
        {"title":"Hidden","subview":true,"cards":[{"type":"tile","entity":"light.x"}]}]}"""
    private fun json() = JSONObject(config)
    private val board = HaBoard.of("my-home", "Home", json())!!
    private fun e(id: String, state: String, attributes: String = "{}") = id to HaEntity(id, state, JSONObject(attributes))
    private val things = mapOf(e("switch.heater", "off"), e("switch.lamp", "on"), e("switch.dining", "off"), e("camera.hall", "idle"), e("lock.front", "locked"),
        e("cover.garage", "closed", """{"device_class":"garage"}"""), e("switch.gate", "off"), e("remote.tv", "on"), e("script.x", "off"), e("light.a", "on"))
    private val find: (String) -> HaEntity? = { things[it] }
    private fun card(action: String, entity: String? = null, name: String = "Go") = HaCard(JSONObject().put("type", "button").put("name", name).put("entity", entity ?: JSONObject.NULL).put("tap_action", JSONObject(action)))
    private fun question(action: String, entity: String? = null, name: String = "Go") = (HaBoard.tap(card(action, entity, name), "tap_action", board, find) as HaTap.Run).action.question

    @Test fun `the pages, groups and widths are the ones on the dashboard`() {
        assertEquals(listOf("Home", "Camera"), board.views.map { it.title })
        val home = board.views[0]
        assertEquals(listOf("sensor.power", "sensor.t"), home.badges.map { it.entity })
        assertEquals(listOf(12, 6, 6, 12, 12), home.sections[0].cards.map { it.columns(12) })
        assertEquals(listOf(24, 12, 12, 6), home.sections[1].cards.map { it.columns(24) })
        assertEquals("Heater", board.cardOf("switch.heater")!!.name)
        assertEquals(listOf("Left"), board.cameraButtons("camera.hall").map { it.name })
        assertTrue("switch.dining" in board.entities && "light.x" !in board.entities)
        assertNull(HaBoard.of("map", "Map", JSONObject("""{"strategy":{"type":"map"}}""")))
        assertEquals(listOf("my-home", "other", null), HaBoard.order(listOf(JSONObject("""{"url_path":"map"}"""), JSONObject("""{"url_path":"other"}"""), JSONObject("""{"url_path":"my-home"}"""))).map { it.first })
    }

    @Test fun `a card only shows when its rule says so`() {
        val c = board.views[0].sections[1].cards.last()
        assertTrue(c.visible(find)); assertFalse(c.visible { null })
        fun holds(s: String) = HaBoard.holds(JSONObject(s), null) { HaEntity(it, "21.5", JSONObject()) }
        assertTrue(holds("""{"condition":"numeric_state","entity":"sensor.t","above":20,"below":22}"""))
        assertFalse(holds("""{"condition":"numeric_state","entity":"sensor.t","above":22}"""))
        assertFalse(holds("""{"condition":"not","conditions":[{"condition":"state","entity":"sensor.t","state":"21.5"}]}"""))
        assertTrue(holds("""{"condition":"screen","media_query":"(min-width: 1px)"}"""))
    }

    @Test fun `your own question is asked, and plain switches just switch`() {
        val (_, heater, lamp) = board.views[0].sections[0].cards
        assertEquals(HaTap.Run(HaAction("switch", "turn_on", "switch.heater", question = "Is someone there?")), HaBoard.tap(heater, "tap_action", board, find))
        assertEquals("the icon must not go round the question", HaBoard.tap(HaCard(JSONObject(heater.json.toString()).put("icon_tap_action", heater.json.get("tap_action"))), "icon_tap_action", board, find), HaBoard.tap(heater, "tap_action", board, find))
        assertEquals(HaTap.Run(HaAction("switch", "turn_off", "switch.lamp")), HaBoard.tap(lamp, "tap_action", board, find))
        assertEquals(HaTap.Go("camera"), HaBoard.tap(card("""{"action":"navigate","navigation_path":"/my-home/camera"}"""), "tap_action", board, find))
        assertEquals(HaTap.None, HaBoard.tap(card("""{"action":"navigate","navigation_path":"/other/camera"}"""), "tap_action", board, find))
    }

    @Test fun `everyday buttons work with one tap`() {
        val left = HaBoard.tap(board.cameraButtons("camera.hall")[0], "tap_action", board, find) as HaTap.Run
        assertEquals(HaAction("onvif", "ptz", "camera.hall", mapOf("pan" to "LEFT", "speed" to 0.5), null, mapOf("entity_id" to "camera.hall")), left.action)
        assertNull(question("""{"action":"perform-action","perform_action":"switch.turn_off","target":{"entity_id":["switch.heater","switch.lamp"]},"data":{}}"""))
        assertNull(question("""{"action":"perform-action","perform_action":"remote.send_command","target":{"entity_id":"remote.tv"},"data":{"command":"HOME"}}"""))
        assertEquals("All off?", question("""{"action":"perform-action","perform_action":"switch.turn_off","target":{"entity_id":"switch.lamp"},"confirmation":{"text":"All off?"}}"""))
    }

    @Test fun `ways into the house always ask, whatever the card says`() {
        listOf(
            """{"action":"perform-action","perform_action":"lock.unlock","target":{"entity_id":"lock.front"}}""",
            """{"action":"call-service","service":"cover.open_cover","target":{"entity_id":"cover.garage"}}""",
            """{"action":"perform-action","perform_action":"homeassistant.turn_on","target":{"entity_id":"cover.garage"}}""",
            """{"action":"perform-action","perform_action":"homeassistant.toggle","target":{"entity_id":["light.a","lock.front"]}}""",
            """{"action":"perform-action","perform_action":"switch.turn_on","target":{"entity_id":"switch.gate"}}""",
            """{"action":"perform-action","perform_action":"switch.turn_on","target":{"entity_id":"switch.unheard_of"}}""",
            """{"action":"perform-action","perform_action":"switch.turn_on","target":{"area_id":"hall"}}""",
            """{"action":"perform-action","perform_action":"switch.turn_on","target":{"entity_id":"switch.lamp","area_id":"hall"}}""",
            """{"action":"perform-action","perform_action":"switch.turn_on","target":{"entity_id":"switch.lamp"},"data":{"entity_id":"switch.gate"}}""",
            """{"action":"perform-action","perform_action":"remote.send_command","target":{"entity_id":"remote.tv"},"data":{"command":"open_garage"}}""",
            """{"action":"perform-action","perform_action":"alarm_control_panel.alarm_disarm","target":{"entity_id":"alarm_control_panel.a"}}""",
            """{"action":"perform-action","perform_action":"script.turn_on","target":{"entity_id":"script.x"}}""",
            """{"action":"perform-action","perform_action":"homeassistant.restart"}""",
        ).forEach { assertNotNull(it, question(it)) }
        assertNotNull(question("""{"action":"toggle"}""", "lock.front"))
        assertNotNull(question("""{"action":"toggle"}""", "cover.garage"))
        assertNotNull(question("""{"action":"perform-action","perform_action":"switch.turn_on","target":{"entity_id":"switch.lamp"}}""", name = "Open the gate"))
    }

    @Test fun `a new device goes under its heading, and nothing else changes`() {
        val config = json()
        val spots = HaBoard.spots(config)
        assertEquals(listOf("Lounge · Home", "Dining · Home", "Home, group 2", "Camera, group 1"), spots.map { it.label })
        val card = HaBoard.cardFor(things["light.a"]!!, "Reading lamp")
        assertTrue(HaBoard.add(config, spots[0], card))
        assertEquals(listOf(null, "switch.heater", "switch.lamp", "light.a", null, "switch.dining"), HaBoard.of("my-home", "", config)!!.views[0].sections[0].cards.map { it.entity })
        assertEquals("Reading lamp", HaBoard.of("my-home", "", config)!!.cardOf("light.a")!!.name)
        val after = HaBoard.of("my-home", "", config)!!
        val lamp = after.cardOf("light.a")!!
        assertTrue(HaBoard.canRemove(after, lamp))
        val newest = JSONObject(config.toString())
        assertTrue(HaBoard.remove(newest, after, lamp))
        assertEquals("back to exactly how it was", json().plain(), newest.plain())
        assertFalse("already gone", HaBoard.remove(newest, after, lamp))
        assertFalse("the heading moved meanwhile", HaBoard.add(config, spots[0].copy(at = 2), card))
        assertTrue(HaBoard.addGroup(config, json(), 1, "Garden", card))
        assertEquals("Garden · Camera", HaBoard.spots(config).last().label)
    }

    private fun boardOf(s: String) = HaBoard.of("my-home", "", JSONObject(s))!!

    @Test fun `of two cards alike, the one you chose goes`() {
        val b = boardOf("""{"views":[{"path":"a","sections":[{"cards":[{"type":"tile","entity":"light.a"}]}]},{"path":"b","sections":[{"cards":[{"type":"tile","entity":"light.a"},{"type":"tile","entity":"light.b"}]}]}]}""")
        val second = b.views[1].sections[0].cards[0]
        val config = JSONObject(b.json.toString())
        assertTrue(HaBoard.remove(config, b, second))
        val left = HaBoard.of("my-home", "", config)!!.views
        assertEquals(listOf(listOf("light.a"), listOf("light.b")), left.map { v -> v.sections[0].cards.map { it.entity } })
        val changed = JSONObject(b.json.toString()).put("title", "New"); val before = changed.plain()
        assertFalse("which one is meant can't be told any more", HaBoard.remove(changed, b, second))
        assertEquals(before, changed.plain())
    }

    @Test fun `cards in stacks, conditions, badges and older pages can go too`() {
        val b = boardOf("""{"views":[{"badges":[{"entity":"sensor.b"}],"cards":[{"type":"vertical-stack","cards":[{"type":"tile","entity":"light.a"},{"type":"tile","entity":"light.b"}]},
            {"type":"conditional","conditions":[],"card":{"type":"tile","entity":"light.c"}},{"type":"conditional","conditions":[],"card":{"type":"vertical-stack","cards":[{"type":"tile","entity":"light.d"},{"type":"tile","entity":"light.e"}]}}]}]}""")
        val all = b.views[0].badges + b.views[0].sections.flatMap { it.cards }
        assertEquals(6, all.size)
        all.forEach { c ->
            val config = JSONObject(b.json.toString())
            assertTrue(c.entity, HaBoard.remove(config, b, c))
            assertEquals(b.entities - c.entity!!, HaBoard.of("", "", config)!!.entities)
        }
    }

    @Test fun `a new group goes on the page you are on`() {
        val b = boardOf("""{"views":[{"title":"Old","cards":[{"type":"tile","entity":"light.a"}]},{"title":"One","sections":[{"cards":[{"type":"tile","entity":"light.a"}]}]},{"title":"Two","sections":[{"cards":[{"type":"tile","entity":"light.b"}]}]}]}""")
        assertEquals(2, HaBoard.pageForGroup(b, b.views[2])!!.index)
        assertEquals("an older page has no groups", 1, HaBoard.pageForGroup(b, b.views[0])!!.index)
        val moved = JSONObject("""{"views":[{"title":"Two","sections":[]},{"title":"Old"},{"title":"One","sections":[]}]}""")
        assertFalse(HaBoard.addGroup(moved, b.json, 2, "Garden", JSONObject()))
    }

    @Test fun `a plug that works the garage asks, whichever way it is switched`() {
        val more = things + mapOf(e("switch.relay", "off"), e("switch.all", "off", """{"entity_id":["switch.lamp","switch.gate"]}"""), e("switch.two", "off", """{"entity_id":["switch.lamp","switch.relay"]}"""),
            e("cover.blinds", "closed", """{"device_class":"blind"}"""), e("cover.mixed", "closed", """{"device_class":"blind","entity_id":["cover.garage"]}"""), e("scene.eve", "x", """{"entity_id":["light.a","switch.relay"]}"""))
        val look: (String) -> HaEntity? = { more[it] }
        fun plain(id: String) = HaModel.tap(more[id]!!, look)!!
        val b = boardOf("""{"views":[{"sections":[{"cards":[{"type":"entities","entities":[{"entity":"switch.relay","name":"Garage door"},{"entity":"switch.lamp"}]},{"type":"tile","entity":"switch.lamp"}]}]}]}""")
        assertNull("nothing says so yet", HaBoard.guard(plain("switch.relay"), null, look).question)
        assertNotNull("named so on a card elsewhere", HaBoard.guard(plain("switch.relay"), b, look).question)
        assertNotNull("in a scene", HaBoard.guard(plain("scene.eve"), b, look).question)
        assertNotNull("a group holding it", HaBoard.guard(plain("switch.two"), b, look).question)
        assertNotNull("a group holding a gate", HaBoard.guard(plain("switch.all"), null, look).question)
        assertNotNull("blinds with a garage door among them", HaBoard.guard(plain("cover.mixed"), null, look).question)
        assertNotNull("the home screen", HaBoard.quickTap(more["switch.relay"]!!, b, look)!!.question)
        val named = HaCard(JSONObject("""{"type":"tile","entity":"switch.relay","name":"Garage door","tap_action":{"action":"toggle"}}"""))
        listOf("tap_action", "icon_tap_action").forEach { assertNotNull(it, (HaBoard.tap(named, it, null, look) as HaTap.Run).action.question) }
        val turnOn = """"tap_action":{"action":"perform-action","perform_action":"switch.turn_on","target":{"entity_id":"switch.relay"}}"""
        assertNotNull("on the garage door's own card", (HaBoard.tap(HaCard(JSONObject("""{"type":"tile","entity":"cover.garage",$turnOn}""")), "tap_action", null, look) as HaTap.Run).action.question)
        val beside = boardOf("""{"views":[{"sections":[{"cards":[{"type":"tile","entity":"lock.front",$turnOn}]}]}]}""")
        assertNotNull("switched from another card", HaBoard.guard(plain("switch.relay"), beside, look).question)
        listOf("switch.lamp", "light.a", "cover.blinds").forEach { assertNull(it, HaBoard.guard(plain(it), b, look).question) }
        assertNull("stopping a door is always allowed", HaBoard.guard(HaModel.stopCover(more["cover.garage"]!!), b, look).question)
    }

    @Test fun `your question is asked from every place that switches the device`() {
        val heater = things["switch.heater"]!!; val plain = HaModel.tap(heater, find)!!
        assertEquals("Is someone there?", HaBoard.guard(plain, board, find).question)
        assertEquals("Is someone there?", HaBoard.quickTap(heater, board, find)!!.question)
        assertEquals("the icon", "Is someone there?", (HaBoard.tap(board.cardOf("switch.heater")!!, "icon_tap_action", board, find) as HaTap.Run).action.question)
        assertNull(HaBoard.quickTap(things["switch.dining"]!!, board, find)!!.question)
        val shy = boardOf("""{"views":[{"sections":[{"cards":[{"type":"tile","entity":"switch.lamp","tap_action":{"action":"none"}}]}]}]}""")
        assertNotNull("a card made not to switch", HaBoard.quickTap(things["switch.lamp"]!!, shy, find)!!.question)
    }

    @Test fun `odd numbers don't stop Novrin`() {
        listOf("NaN", "Infinity", "-Infinity").forEach { HaModel.describe(HaEntity("sensor.x", it, JSONObject())) }
        assertEquals("–", HaModel.number(Double.NaN))
    }

    @Test fun `something new is at the top of the list`() {
        val list = listOf(e("sensor.a", "1"), e("switch.lamp", "on"), e("switch.new_plug", "off"), e("light.gone", "unavailable")).map { it.second }
        assertEquals(listOf("switch.new_plug", "sensor.a", "light.gone", "switch.lamp"), list.sortedWith(HaBoard.pickOrder(setOf("switch.lamp"))).map { it.id })
        assertEquals("0.48 kWh", HaModel.describe(HaEntity("sensor.e", "0.481", JSONObject("""{"device_class":"energy","unit_of_measurement":"kWh"}"""))))
    }

    @Test fun `charts keep every peak, and have round numbers at the side`() {
        val points = (0 until 28_000).map { HaPoint(it.toDouble(), if (it == 777) 900f else if (it == 20_001) -5f else 60f + it % 3) }
        val thin = HaBoard.thin(points, 300)
        assertTrue(thin.size <= 600)
        assertEquals(900f, thin.maxOf { it.value }); assertEquals(-5f, thin.minOf { it.value })
        assertEquals(thin.map { it.at }, thin.map { it.at }.sorted())
        assertEquals(listOf(0f, 50f, 100f, 150f, 200f, 250f), HaBoard.ticks(0f, 205f))
        assertEquals(2, HaBoard.ticks(0f, 0f).toSet().size.coerceAtMost(2))
        val h = JSONObject("""{"sensor.p":[{"s":"1.5","lu":10.5},{"s":"unavailable","lu":11},{"s":"2","lu":12,"lc":11.5}]}""")
        assertEquals(listOf(HaPoint(10.5, 1.5f), HaPoint(11.5, 2f)), HaBoard.history(h, "sensor.p"))
        assertEquals(emptyList<HaPoint>(), HaBoard.history(h, "sensor.q"))
    }

    @Test fun `sections fill the rows as they do in Home Assistant`() {
        assertEquals(listOf(listOf(0, 1, 2), listOf(3, 4, 5), listOf(6)), HaBoard.rows(listOf(1, 1, 1, 1, 1, 1, 2), 3))
        assertEquals(listOf(listOf(0, 2), listOf(1)), HaBoard.rows(listOf(1, 2, 1), 2))
        assertEquals(listOf(listOf(0), listOf(1)), HaBoard.rows(listOf(2, 1), 1))
        assertEquals(listOf(listOf(12), listOf(6, 6), listOf(6), listOf(12)), HaBoard.lines(listOf(12, 6, 6, 6, 12), 12) { it })
    }

    @Test fun `times and states read naturally`() {
        val now = 1_800_000_000_000
        assertEquals(listOf("just now", "5 min ago", "13 h ago", "yesterday", "3 days ago", null), listOf(now - 5, now - 300_000, now - 13 * 3_600_000L, now - 30 * 3_600_000L, now - 80 * 3_600_000L, 0).map { HaBoard.ago(it, now) })
        val w = HaEntity("weather.home", "clear-night", JSONObject("""{"temperature":3.6,"temperature_unit":"°C"}"""), now)
        assertEquals("Clear, night · 3.6°C", HaBoard.words(HaCard(JSONObject("""{"state_content":["state","temperature"]}""")), w, now))
        assertEquals(1_798_000_000_000, HaEntity.of(JSONObject("""{"entity_id":"a.b","state":"on","last_changed":"${java.time.Instant.ofEpochMilli(1_798_000_000_000)}"}"""))!!.changed)
    }

    @Test fun `the TV's buttons follow what it can do`() {
        val on = HaEntity("media_player.tv", "playing", JSONObject("""{"supported_features":22961}"""))
        assertEquals(listOf("power", "skip-previous", "pause", "skip-next"), HaBoard.playback(on).map { it.first })
        assertTrue(HaBoard.playback(on.copy(state = "unavailable")).all { it.third == null })
        assertEquals(HaAction("media_player", "turn_on", "media_player.tv"), HaBoard.playback(on.copy(state = "off")).single().third)
    }
}
