package com.dele.ascend.home

import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLException

/** Home Assistant no longer accepts the sign-in: you have to sign in again. */
class HaSignInException(message: String) : Exception(message)

/** Signing in the way Home Assistant's own apps do: its login page gives a one-time code, swapped here for a key. */
class HaAuth(private val http: OkHttpClient) {
    data class Tokens(val access: String, val refresh: String?, val expiresInSeconds: Long)

    /** One sign-in attempt. [state] and [verifier] make sure the answer belongs to this attempt and to nobody else. */
    class Attempt(val base: String) {
        val clientId = "$base/"
        val redirect = "$base/novrin-signed-in"
        val state = random()
        val verifier = random()
        val url: String = "$base/auth/authorize".toHttpUrl().newBuilder()
            .addQueryParameter("response_type", "code").addQueryParameter("client_id", clientId)
            .addQueryParameter("redirect_uri", redirect).addQueryParameter("state", state)
            .addQueryParameter("code_challenge", challenge(verifier)).addQueryParameter("code_challenge_method", "S256")
            .build().toString()

        /** True when the login page is finished and is handing over the code. */
        fun isAnswer(url: String) = url.substringBefore('?') == redirect

        fun code(url: String): String? = runCatching {
            val u = url.toHttpUrl()
            u.queryParameter("code").takeIf { isAnswer(url) && u.queryParameter("state") == state }?.ifBlank { null }
        }.getOrNull()

        /** The login page may only move around inside your own Home Assistant. */
        fun allows(url: String) = runCatching { val a = url.toHttpUrl(); val b = clientId.toHttpUrl(); a.scheme == b.scheme && a.host == b.host && a.port == b.port }.getOrDefault(false)
    }

    fun exchange(attempt: Attempt, code: String): Tokens = token(attempt.base, FormBody.Builder().add("grant_type", "authorization_code")
        .add("code", code).add("client_id", attempt.clientId).add("code_verifier", attempt.verifier).build())

    fun refresh(base: String, refresh: String): Tokens =
        token(base, FormBody.Builder().add("grant_type", "refresh_token").add("refresh_token", refresh).add("client_id", "$base/").build())

    fun revoke(base: String, refresh: String) {
        http.newCall(Request.Builder().url("$base/auth/revoke").post(FormBody.Builder().add("token", refresh).build()).build()).execute().close()
    }

    private fun token(base: String, form: FormBody): Tokens =
        http.newCall(Request.Builder().url("$base/auth/token").post(form).build()).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (r.code == 400 || r.code == 401 || r.code == 403) throw HaSignInException("Home Assistant didn't accept the sign-in. Please sign in again.")
            val json = if (r.isSuccessful) runCatching { JSONObject(body) }.getOrNull() else null
            val access = json?.optString("access_token")?.ifBlank { null } ?: throw NotHomeAssistant(r.code)
            Tokens(access, json.optString("refresh_token").ifBlank { null }, json.optLong("expires_in", 1800))
        }

    companion object {
        /** No redirects: a sign-in must never be passed on to another address. */
        fun http(): OkHttpClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .connectTimeout(8, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).pingInterval(20, TimeUnit.SECONDS).build()

        private fun random() = ByteArray(32).also { SecureRandom().nextBytes(it) }.let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
        fun challenge(verifier: String): String =
            Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
    }
}

/** The device moved to a network that isn't your home's, so the sign-in was not sent. */
class OtherNetwork : Exception()

/** Something answered, but not the way Home Assistant does. */
class NotHomeAssistant(val code: Int) : Exception("HTTP $code")

/**
 * One live connection to Home Assistant. Everything it hears is passed to [Listener], in order, on OkHttp's thread.
 * [access] is only asked for once the other side has introduced itself the way Home Assistant does, so nothing else gets the sign-in.
 */
class HaClient(private val http: OkHttpClient, private val base: String, private val access: () -> String, private val listener: Listener) {
    interface Listener {
        fun onStates(states: List<HaEntity>)
        fun onChanged(id: String, entity: HaEntity?)
        fun onRegistry(registry: HaRegistry)
        /** Called once, when the connection is over. */
        fun onClosed(reason: Throwable)
    }

    private val ids = AtomicInteger()
    private val waiting = java.util.concurrent.ConcurrentHashMap<Int, (JSONObject) -> Unit>()
    private val listening = java.util.concurrent.ConcurrentHashMap<Int, (JSONObject) -> Unit>()
    private val over = java.util.concurrent.atomic.AtomicBoolean()
    @Volatile private var socket: WebSocket? = null

    fun connect() {
        socket = http.newWebSocket(Request.Builder().url("$base/api/websocket").build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { socket = webSocket }
            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    // Newer versions may bundle several messages in one list.
                    if (text.trimStart().startsWith("[")) JSONArray(text).objects().forEach { handle(webSocket, it) } else handle(webSocket, JSONObject(text))
                }.onFailure { end(it) }
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); end(ConnectException("closed")) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = end(if (response != null && response.code != 101) NotHomeAssistant(response.code) else t)
        })
    }

    fun close() { if (over.compareAndSet(false, true)) dropWaiting(); socket?.close(1000, null) }

    private fun end(reason: Throwable) {
        if (!over.compareAndSet(false, true)) return
        socket?.cancel()
        dropWaiting()
        listener.onClosed(reason)
    }

    private fun dropWaiting() {
        val lost = JSONObject().put("success", false).put("error", JSONObject().put("message", "The connection to Home Assistant was lost."))
        // Not toList(): answers leave this map on another thread, and copying a map that empties meanwhile throws.
        for (id in waiting.keys) waiting.remove(id)?.invoke(lost)
    }

    private fun handle(ws: WebSocket, m: JSONObject) {
        when (m.optString("type")) {
            "auth_required" -> { val key = access(); if (!over.get()) ws.send(JSONObject().put("type", "auth").put("access_token", key).toString()) }
            "auth_invalid" -> end(HaSignInException("Home Assistant didn't accept the sign-in. Please sign in again."))
            "auth_ok" -> begin()
            "event" -> listening[m.optInt("id")]?.let { hear -> m.optJSONObject("event")?.let(hear) } ?: m.optJSONObject("event")?.optJSONObject("data")?.let { d ->
                val id = d.optString("entity_id")
                if (id.isNotBlank()) listener.onChanged(id, d.optJSONObject("new_state")?.let { HaEntity.of(it) })
            }
            "result" -> waiting.remove(m.optInt("id"))?.invoke(m)
        }
    }

    /** First listen for changes, then read everything, so no change can slip in between. */
    private fun begin() {
        send(JSONObject().put("type", "subscribe_events").put("event_type", "state_changed")) {}
        send(JSONObject().put("type", "get_states")) { r ->
            if (r.optBoolean("success")) listener.onStates(r.optJSONArray("result").objects().mapNotNull { HaEntity.of(it) })
            else end(ConnectException("no states"))
        }
        // Rooms. An older version, or an account without the right, may refuse these; everything then sits in one list.
        var areas: JSONArray? = null; var devices: JSONArray? = null
        send(JSONObject().put("type", "config/area_registry/list")) { areas = it.optJSONArray("result") }
        send(JSONObject().put("type", "config/device_registry/list")) { devices = it.optJSONArray("result") }
        send(JSONObject().put("type", "config/entity_registry/list_for_display")) { if (!over.get()) listener.onRegistry(HaRegistry.of(areas, devices, it.optJSONObject("result"))) }
    }

    /** Asks something. [answer] gets Home Assistant's whole reply, on the network's thread. */
    fun ask(message: JSONObject, answer: (JSONObject) -> Unit) { send(message, answer = answer) }

    /** Keeps hearing about something until the returned function is called. [refused] gets the reason when it can't. */
    fun subscribe(message: JSONObject, refused: (String) -> Unit = {}, hear: (JSONObject) -> Unit): () -> Unit {
        val id = send(message, hear) { r -> if (!r.optBoolean("success")) refused(problem(r)) }
        return { if (listening.remove(id) != null && !over.get()) send(JSONObject().put("type", "unsubscribe_events").put("subscription", id)) {} }
    }

    private fun send(message: JSONObject, hear: ((JSONObject) -> Unit)? = null, answer: (JSONObject) -> Unit): Int = synchronized(ids) {
        val id = ids.incrementAndGet()
        waiting[id] = answer
        if (hear != null) listening[id] = hear
        // A connection that has just ended never answers, so say so now.
        if (over.get() || socket?.send(message.put("id", id).toString()) != true) waiting.remove(id)?.invoke(JSONObject().put("success", false)
            .put("error", JSONObject().put("message", "Not connected to Home Assistant.")))
        id
    }

    /** Runs [action]. [done] gets null when it worked, or what went wrong. */
    fun call(action: HaAction, done: (String?) -> Unit) = send(JSONObject().put("type", "call_service").put("domain", action.domain).put("service", action.service)
        .put("service_data", JSONObject(action.data)).apply {
            val target = action.target ?: mapOf("entity_id" to action.entity)
            if (target.isNotEmpty()) put("target", JSONObject(target))
        }) { r -> done(if (r.optBoolean("success")) null else problem(r)) }

    companion object {
        fun problem(r: JSONObject): String = r.optJSONObject("error")?.optString("message")?.ifBlank { null } ?: "Home Assistant couldn't do that."
    }
}

/** Why Home Assistant can't be reached, in plain words. */
fun haProblem(t: Throwable, base: String): String {
    val where = base.substringAfter("://")
    return when (t) {
        is HaSignInException -> t.message ?: "Please sign in again."
        is NotHomeAssistant -> if (t.code in 500..599) "Home Assistant is starting up or not ready yet." else "Something answers at $where, but it isn't Home Assistant."
        is UnknownHostException -> "Can't find $where. Check the address, and that you are on your home Wi-Fi."
        is SSLException -> "The secure connection to $where isn't trusted. Check its certificate."
        is SocketTimeoutException -> "$where isn't answering. Is Home Assistant on, and are you on your home Wi-Fi?"
        is ConnectException -> "Can't reach Home Assistant at $where. Is it on, and are you on your home Wi-Fi?"
        else -> "The connection to Home Assistant was lost."
    }
}
