package com.dele.ascend.home

import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.LinkedBlockingQueue

/** Behaves like Home Assistant. With [admin] false it refuses the list of rooms, as it does for some accounts. */
class Pretend(private val admin: Boolean = true, private val token: String = "good") : WebSocketListener() {
    val calls = LinkedBlockingQueue<JSONObject>()
    @Volatile var socket: WebSocket? = null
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

