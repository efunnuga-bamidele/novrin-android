package com.dele.ascend.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.net.SocketTimeoutException

/**
 * Stays connected to Home Assistant and holds the live picture of the home.
 * Everything here happens on [scope]'s one thread (the main thread in the app).
 */
class HaLink(private val scope: CoroutineScope, private val http: OkHttpClient, private val waits: List<Long> = listOf(2_000, 5_000, 10_000, 30_000, 60_000),
             /** False on a network where this sign-in must not be used. Asked before every use, from any thread. */
             private val atHome: (HaSignIn) -> Boolean = { true }) {
    enum class Status { NOT_SET_UP, CONNECTING, LIVE, UNREACHABLE, OTHER_NETWORK, SIGN_IN }

    var status by mutableStateOf(Status.NOT_SET_UP); private set
    var problem by mutableStateOf(""); private set
    val entities = mutableStateMapOf<String, HaEntity>()
    var rooms by mutableStateOf<List<HaRoom>>(emptyList()); private set
    var scenes by mutableStateOf<List<String>>(emptyList()); private set

    private val auth = HaAuth(http)
    private var registry = HaRegistry()
    private var signIn: HaSignIn? = null
    private var loop: Job? = null
    /** The connection in charge. An older one may still be finishing; it must not touch anything any more. */
    private var current: Any? = null
    private var client: HaClient? = null
    private val nudge = Channel<Unit>(Channel.CONFLATED)

    /** Uses [s] from now on. */
    fun use(s: HaSignIn) { forget(); signIn = s; start() }

    fun forget() {
        stop()
        signIn = null; problem = ""; registry = HaRegistry(); entities.clear(); arrange()
        status = Status.NOT_SET_UP
    }

    /** Connects, or tries again at once when it is waiting to. */
    fun start() {
        val s = signIn ?: return
        if (!atHome(s)) { stop(); problem = ""; status = Status.OTHER_NETWORK; return }
        if (loop?.isActive == true) { nudge.trySend(Unit); return }
        if (status == Status.SIGN_IN) return
        status = Status.CONNECTING
        loop = scope.launch { keepConnected(s) }
    }

    /** Lets go at once, without waiting for a slow answer. */
    fun stop() {
        loop?.cancel(); loop = null
        current = null
        client?.close(); client = null
        if (status == Status.LIVE || status == Status.UNREACHABLE) status = Status.CONNECTING
    }

    private suspend fun keepConnected(s: HaSignIn) {
        var tries = 0
        while (true) {
            val ended = Channel<Throwable>(Channel.CONFLATED)
            val me = Any(); current = me
            var wasLive = false
            fun post(f: () -> Unit) { scope.launch { if (current === me) f() } }
            var patience: Job? = null
            var mine: HaClient? = null
            val reason: Throwable = try {
                val access = {
                    if (!atHome(s)) throw OtherNetwork()
                    if (s.refresh) auth.refresh(s.base, s.secret).access else s.secret
                }
                patience = scope.launch { delay(25_000); if (!wasLive) ended.trySend(SocketTimeoutException()) }
                mine = HaClient(http, s.base, access, object : HaClient.Listener {
                    override fun onStates(states: List<HaEntity>) = post {
                        val now = states.associateBy { it.id }
                        entities.keys.toList().filter { it !in now }.forEach { entities.remove(it) }
                        entities.putAll(now)
                        arrange(); wasLive = true; problem = ""; status = Status.LIVE
                    }
                    override fun onChanged(id: String, entity: HaEntity?) = post {
                        val isNew = id !in entities
                        if (entity == null) entities.remove(id) else entities[id] = entity
                        if (isNew || entity == null) arrange()
                    }
                    override fun onRegistry(registry: HaRegistry) = post { this@HaLink.registry = registry; arrange() }
                    override fun onClosed(reason: Throwable) { ended.trySend(reason) }
                })
                client = mine
                mine.connect()
                ended.receive()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { e }
            finally {
                patience?.cancel(); mine?.close()
                if (current === me) { client = null; current = null }
            }
            if (reason is OtherNetwork || !atHome(s)) { problem = ""; status = Status.OTHER_NETWORK; return }
            problem = haProblem(reason, s.base)
            if (reason is HaSignInException) { status = Status.SIGN_IN; return }
            status = Status.UNREACHABLE
            if (wasLive) tries = 0
            while (nudge.tryReceive().isSuccess) Unit
            withTimeoutOrNull(waits[tries.coerceAtMost(waits.lastIndex)]) { nudge.receive() }
            tries++
        }
    }

    private fun arrange() {
        rooms = HaModel.rooms(entities.values, registry)
        scenes = HaModel.scenes(entities.values, registry).map { it.id }
    }

    /** Runs [action]. Anything with a question is refused until you have said yes to it. */
    fun run(action: HaAction, confirmed: Boolean = false, done: (String?) -> Unit) {
        if (action.question != null && !confirmed) { done("Please confirm first."); return }
        val c = client
        if (c == null || status != Status.LIVE) { done("Home Assistant isn't connected right now."); return }
        c.call(action) { error -> scope.launch { done(error) } }
    }
}
