package com.dele.ascend.home

import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.net.UnknownHostException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Talks to a small stand-in for Home Assistant, over a real connection. */
class HaClientTest {
    private val server = MockWebServer()
    private val http = HaAuth.http()
    private val base get() = "http://${server.hostName}:${server.port}"

    @Before fun start() = server.start()
    @After fun stop() { http.dispatcher.cancelAll(); http.connectionPool.evictAll(); runCatching { server.shutdown() } }

    private class Heard : HaClient.Listener {
        val events = LinkedBlockingQueue<Any>()
        override fun onStates(states: List<HaEntity>) { events.add(states.map { it.id to it.state }) }
        override fun onChanged(id: String, entity: HaEntity?) { events += "$id=${entity?.state}" }
        override fun onRegistry(registry: HaRegistry) { events += registry }
        override fun onClosed(reason: Throwable) { events += reason }
        fun next(): Any = events.poll(5, TimeUnit.SECONDS) ?: error("nothing heard")
    }

    /** Behaves like Home Assistant. With [admin] false it refuses the list of rooms, as it does for some accounts. */
    private inner class Pretend(private val admin: Boolean = true, private val token: String = "good") : WebSocketListener() {
        val calls = LinkedBlockingQueue<JSONObject>()
        var socket: WebSocket? = null
        override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) { socket = webSocket; webSocket.send("""{"type":"auth_required","ha_version":"2026.1"}""") }
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, reason) }
        override fun onMessage(webSocket: WebSocket, text: String) {
            val m = JSONObject(text)
            fun answer(result: String) = webSocket.send("""{"id":${m.getInt("id")},"type":"result","success":true,"result":$result}""")
            fun refuse(why: String) = webSocket.send("""{"id":${m.getInt("id")},"type":"result","success":false,"error":{"code":"unauthorized","message":"$why"}}""")
            when (m.getString("type")) {
                "auth" -> if (m.getString("access_token") == token) webSocket.send("""{"type":"auth_ok"}""") else webSocket.send("""{"type":"auth_invalid","message":"no"}""")
                "subscribe_events" -> answer("null")
                "get_states" -> answer("""[{"entity_id":"light.a","state":"off","attributes":{}},{"entity_id":"lock.front","state":"locked","attributes":{}}]""")
                "config/area_registry/list" -> if (admin) answer("""[{"area_id":"k","name":"Kitchen"}]""") else refuse("Unauthorized")
                "config/device_registry/list" -> if (admin) answer("""[{"id":"d","area_id":"k"}]""") else refuse("Unauthorized")
                "config/entity_registry/list_for_display" -> if (admin) answer("""{"entities":[{"ei":"light.a","di":"d"}]}""") else refuse("Unauthorized")
                "call_service" -> { calls += m; if (m.getString("domain") == "light") answer("{}") else refuse("Lock is jammed") }
            }
        }
    }

    private fun connect(pretend: Pretend): Pair<HaClient, Heard> {
        server.enqueue(MockResponse().withWebSocketUpgrade(pretend))
        val heard = Heard()
        return HaClient(http, base, "good", heard).also { it.connect() } to heard
    }

    @Test fun `reads every state and room, then follows changes`() {
        val pretend = Pretend()
        val (client, heard) = connect(pretend)
        assertEquals(listOf("light.a" to "off", "lock.front" to "locked"), heard.next())
        assertEquals("Kitchen", (heard.next() as HaRegistry).let { it.areas[it.entityArea["light.a"]] })
        pretend.socket!!.send("""{"id":1,"type":"event","event":{"data":{"entity_id":"light.a","new_state":{"entity_id":"light.a","state":"on"}}}}""")
        assertEquals("light.a=on", heard.next())
        pretend.socket!!.send("""[{"id":1,"type":"event","event":{"data":{"entity_id":"light.a","new_state":null}}}]""")
        assertEquals("light.a=null", heard.next())
        client.close()
    }

    @Test fun `without the right to see rooms the states still arrive`() {
        val (client, heard) = connect(Pretend(admin = false))
        assertEquals(2, (heard.next() as List<*>).size)
        assertEquals(HaRegistry(), heard.next())
        client.close()
    }

    @Test fun `switches a light, and passes on why something failed`() {
        val pretend = Pretend()
        val (client, heard) = connect(pretend)
        heard.next()
        val answers = LinkedBlockingQueue<String>()
        client.call(HaAction("light", "turn_on", "light.a", mapOf("brightness_pct" to 40))) { answers += it ?: "worked" }
        assertEquals("worked", answers.poll(5, TimeUnit.SECONDS))
        val sent = pretend.calls.poll(5, TimeUnit.SECONDS)!!
        assertEquals("light.a", sent.getJSONObject("target").getString("entity_id"))
        assertEquals(40, sent.getJSONObject("service_data").getInt("brightness_pct"))
        client.call(HaAction("lock", "unlock", "lock.front")) { answers += it ?: "worked" }
        assertEquals("Lock is jammed", answers.poll(5, TimeUnit.SECONDS))
        client.close()
        client.call(HaAction("light", "turn_on", "light.a")) { answers += it ?: "worked" }
        assertEquals("Not connected to Home Assistant.", answers.poll(5, TimeUnit.SECONDS))
    }

    @Test fun `a refused sign-in is told apart from a lost connection`() {
        val (_, heard) = connect(Pretend(token = "another"))
        assertTrue(heard.next() is HaSignInException)
        val pretend = Pretend()
        val (_, second) = connect(pretend)
        second.next(); second.next()
        pretend.socket!!.close(1001, "restarting")
        val lost = second.next() as Throwable
        assertFalse(lost is HaSignInException)
        assertNull("closed only once", second.events.poll(300, TimeUnit.MILLISECONDS))
    }

    @Test fun `something else at the address is named as such`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("a printer"))
        val heard = Heard()
        HaClient(http, base, "good", heard).connect()
        assertTrue(haProblem(heard.next() as Throwable, base).contains("isn't Home Assistant"))
        assertTrue(haProblem(UnknownHostException(), "http://home.local:8123").startsWith("Can't find home.local:8123"))
    }

    @Test fun `the login page's answer is only taken from the right place and attempt`() {
        val a = HaAuth.Attempt("http://192.168.1.2:8123")
        assertEquals("abc", a.code("${a.redirect}?code=abc&state=${a.state}"))
        assertNull(a.code("${a.redirect}?code=abc&state=other"))
        assertNull(a.code("${a.redirect}?error=access_denied&state=${a.state}"))
        assertNull(a.code("http://192.168.1.3:8123/novrin-signed-in?code=abc&state=${a.state}"))
        assertTrue(a.allows("http://192.168.1.2:8123/auth/authorize?x=1"))
        assertFalse(a.allows("http://192.168.1.2:9999/auth/authorize"))
        assertFalse(a.allows("https://example.com/"))
        // The published example for this method (RFC 7636, appendix B).
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", HaAuth.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test fun `the code is swapped for a key, and a key never follows a redirect`() {
        val auth = HaAuth(http)
        server.enqueue(MockResponse().setBody("""{"access_token":"A","expires_in":1800,"refresh_token":"R","token_type":"Bearer"}"""))
        val attempt = HaAuth.Attempt(base)
        assertEquals(HaAuth.Tokens("A", "R", 1800), auth.exchange(attempt, "abc"))
        val body = server.takeRequest().also { assertEquals("/auth/token", it.path) }.body.readUtf8()
        assertTrue(body.contains("grant_type=authorization_code") && body.contains("code=abc") && body.contains("code_verifier=${attempt.verifier}"))
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"invalid_request"}"""))
        try { auth.refresh(base, "R"); fail() } catch (e: HaSignInException) { }
        server.enqueue(MockResponse().setResponseCode(307).addHeader("Location", "$base/elsewhere"))
        val before = server.requestCount
        try { auth.refresh(base, "R"); fail() } catch (e: NotHomeAssistant) { }
        assertEquals(before + 1, server.requestCount)
    }
}
