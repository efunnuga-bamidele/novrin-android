package com.dele.ascend.home

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HaModelTest {
    private fun e(id: String, state: String, attributes: String = "{}") = HaEntity(id, state, JSONObject(attributes))

    @Test fun `things land in their room, by their own area or their device's`() {
        val registry = HaRegistry.of(
            JSONArray("""[{"area_id":"kitchen","name":"Kitchen"},{"area_id":"bed","name":"Bedroom"}]"""),
            JSONArray("""[{"id":"d1","area_id":"kitchen"},{"id":"d2","area_id":null}]"""),
            JSONObject("""{"entities":[{"ei":"light.a","di":"d1"},{"ei":"light.b","di":"d1","ai":"bed"},{"ei":"switch.c","di":"d2"},
                {"ei":"switch.hidden","di":"d1","hb":true},{"ei":"switch.setup","di":"d1","ec":0}]}"""))
        val rooms = HaModel.rooms(listOf(e("light.a", "on"), e("light.b", "off"), e("switch.c", "on"), e("switch.hidden", "on"), e("switch.setup", "on"),
            e("sensor.signal", "-60", """{"device_class":"signal_strength"}"""), e("automation.x", "on")), registry)
        assertEquals(listOf(HaRoom("Bedroom", listOf("light.b")), HaRoom("Kitchen", listOf("light.a")), HaRoom(HaModel.OTHER_ROOM, listOf("switch.c"))), rooms)
    }

    @Test fun `without a list of areas everything is still shown`() {
        val rooms = HaModel.rooms(listOf(e("light.a", "on")), HaRegistry.of(null, null, null))
        assertEquals(listOf(HaRoom(HaModel.OTHER_ROOM, listOf("light.a"))), rooms)
    }

    @Test fun `everyday things switch with one tap`() {
        assertEquals(HaAction("light", "turn_off", "light.a"), HaModel.tap(e("light.a", "on")))
        assertEquals(HaAction("light", "turn_on", "light.garage"), HaModel.tap(e("light.garage", "off")))
        assertEquals(HaAction("switch", "turn_on", "switch.kettle"), HaModel.tap(e("switch.kettle", "off")))
        assertEquals(HaAction("cover", "open_cover", "cover.blind"), HaModel.tap(e("cover.blind", "closed", """{"device_class":"blind"}""")))
        assertNull(HaModel.tap(e("scene.film", "unknown", """{"entity_id":["light.a","media_player.tv"]}"""))!!.question)
    }

    @Test fun `ways into the house, and anything unknown, always ask first`() {
        listOf(
            e("lock.front", "locked"), e("lock.front", "unlocked"),
            e("cover.garage", "closed", """{"device_class":"garage"}"""), e("cover.x", "closed"), e("cover.roof", "closed", """{"device_class":"window"}"""),
            e("cover.main", "open", """{"device_class":"shutter","friendly_name":"Garage door"}"""),
            e("switch.relay", "off", """{"friendly_name":"Front gate"}"""), e("switch.garage_door", "off", """{"friendly_name":"Relay 1"}"""),
            e("input_boolean.unlock", "off"), e("script.anything", "off"), e("button.press", "unknown"),
            e("scene.away", "unknown", """{"entity_id":["light.a","lock.front"]}"""), e("scene.from_a_hub", "unknown"),
        ).forEach { assertNotNull("${it.id} ${it.state}", HaModel.tap(it)!!.question) }
        listOf("alarm_disarm", "alarm_arm_away", "alarm_arm_home").forEach { assertNotNull(HaModel.alarm(e("alarm_control_panel.a", "x"), it).question) }
    }

    @Test fun `names written as one word are recognised, clocks and outdoor lights are not`() {
        listOf("Frontdoor", "Garage2", "Doorlock", "Gate_relay", "Side entry", "Main entrance").forEach { assertNotNull(it, HaModel.tap(e("switch.x", "off", """{"friendly_name":"$it"}"""))!!.question) }
        listOf("Alarm clock").forEach { assertNotNull(it, HaModel.tap(e("switch.x", "off", """{"friendly_name":"$it"}"""))!!.question) }
        listOf("Clock", "Outdoor heater", "Indoor fan", "Kettle").forEach { assertNull(it, HaModel.tap(e("switch.x", "off", """{"friendly_name":"$it"}"""))!!.question) }
    }

    @Test fun `a scene asks when something in it would ask, or can't be judged`() {
        val home = listOf(e("switch.relay_3", "off", """{"friendly_name":"Garage door"}"""), e("switch.lamp", "off"), e("cover.blind", "open", """{"device_class":"blind"}"""),
            e("cover.main", "open")).associateBy { it.id }
        fun asks(vararg ids: String) = HaModel.tap(e("scene.evening", "unknown", """{"entity_id":[${ids.joinToString(",") { "\"$it\"" }}]}"""), home::get)!!.question != null
        assertTrue(asks("light.a", "switch.relay_3"))
        assertTrue(asks("switch.not_known")); assertTrue(asks("group.everything")); assertTrue(asks("automation.x")); assertTrue(asks("cover.main"))
        assertEquals(false, asks("light.a", "switch.lamp", "cover.blind"))
    }

    @Test fun `sensors and lost devices can't be tapped`() {
        assertNull(HaModel.tap(e("sensor.t", "20")))
        assertNull(HaModel.tap(e("light.a", "unavailable")))
        assertNull(HaModel.tap(e("lock.front", "unavailable")))
    }

    @Test fun `heating steps stay inside the thermostat's limits`() {
        val t = e("climate.hall", "heat", """{"temperature":20,"min_temp":5,"max_temp":21,"target_temp_step":0.5}""")
        assertEquals(20.5, HaModel.warmer(t, 1)!!.data["temperature"])
        assertEquals(21.0, HaModel.warmer(t, 9)!!.data["temperature"])
        assertNull(HaModel.warmer(e("climate.hall", "heat", """{"temperature":21,"max_temp":21}"""), 1))
        assertNull(HaModel.warmer(e("climate.hall", "off", """{"temperature":null}"""), 1))
    }

    @Test fun `states read as plain words`() {
        assertEquals("On · 50%", HaModel.describe(e("light.a", "on", """{"brightness":128,"supported_color_modes":["brightness"]}""")))
        assertEquals("20.5°C", HaModel.describe(e("sensor.t", "20.46", """{"device_class":"temperature","unit_of_measurement":"°C"}""")))
        assertEquals("120 W", HaModel.describe(e("sensor.p", "120.0", """{"unit_of_measurement":"W"}""")))
        assertEquals("Open", HaModel.describe(e("binary_sensor.w", "on", """{"device_class":"window"}""")))
        assertEquals("Not reachable", HaModel.describe(e("light.a", "unavailable")))
        assertEquals("Now 19° · Idle", HaModel.describe(e("climate.h", "heat", """{"current_temperature":19,"hvac_action":"idle"}""")))
        assertTrue(HaModel.alarmNeedsCode(e("alarm_control_panel.a", "disarmed", """{"code_format":"number"}""")))
    }
}
