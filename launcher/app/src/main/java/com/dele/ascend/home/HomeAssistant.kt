package com.dele.ascend.home

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.SocketTimeoutException

/** My Home: the live picture of your Home Assistant, shared by the home card, the My Home page and standby. */
object HomeAssistant {
    enum class Status { NOT_SET_UP, CONNECTING, LIVE, UNREACHABLE, SIGN_IN }

    var status by mutableStateOf(Status.NOT_SET_UP); private set
    /** Why it can't be reached, or why you need to sign in again. */
    var problem by mutableStateOf(""); private set
    var address by mutableStateOf(""); private set
    val entities = mutableStateMapOf<String, HaEntity>()
    var rooms by mutableStateOf<List<HaRoom>>(emptyList()); private set
    var scenes by mutableStateOf<List<String>>(emptyList()); private set
    /** Home Assistants that announce themselves on this Wi-Fi. */
    val found = mutableStateListOf<String>()

    val linked: Boolean get() = status != Status.NOT_SET_UP
    val live: Boolean get() = status == Status.LIVE

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val http by lazy { HaAuth.http() }
    private val auth by lazy { HaAuth(http) }
    private var store: HaStore? = null
    private var signIn: HaSignIn? = null
    private var registry = HaRegistry()
    private var client: HaClient? = null
    private var loop: Job? = null
    private var leaving: Job? = null
    private val nudge = Channel<Unit>(Channel.CONFLATED)

    /** The home screen is showing: connect, and stay connected. */
    fun onVisible(ctx: Context) {
        leaving?.cancel()
        val s = store ?: HaStore(ctx).also { store = it }
        if (signIn == null) {
            signIn = s.load()
            signIn?.let { address = it.base; status = Status.CONNECTING }
        }
        start()
        nudge.trySend(Unit)
    }

    /** Another app is in front: let go after a minute, so the tablet can rest. */
    fun onHidden() {
        leaving?.cancel()
        leaving = scope.launch { delay(60_000); stop(); if (linked && status != Status.SIGN_IN) status = Status.CONNECTING }
    }

    private suspend fun stop() { loop?.cancelAndJoin(); loop = null }

    private fun start() {
        val s = signIn ?: return
        if (loop?.isActive == true || status == Status.SIGN_IN) return
        loop = scope.launch { keepConnected(s) }
    }

    /** Try again now, instead of waiting for the next try. */
    fun retry() { if (status == Status.UNREACHABLE) status = Status.CONNECTING; start(); nudge.trySend(Unit) }

    private suspend fun keepConnected(s: HaSignIn) {
        var tries = 0
        while (true) {
            val ended = Channel<Throwable>(Channel.CONFLATED)
            var wasLive = false
            val me = Any(); connection = me
            // Handed to the main thread in order, and dropped once this connection is no longer the current one.
            fun post(f: () -> Unit) { scope.launch { if (connection === me) f() } }
            var patience: Job? = null
            val reason: Throwable = try {
                val access = if (s.refresh) withContext(Dispatchers.IO) { auth.refresh(s.base, s.secret).access } else s.secret
                patience = scope.launch { delay(25_000); if (!wasLive) ended.trySend(SocketTimeoutException()) }
                val c = HaClient(http, s.base, access, object : HaClient.Listener {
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
                    override fun onRegistry(registry: HaRegistry) = post { this@HomeAssistant.registry = registry; arrange() }
                    override fun onClosed(reason: Throwable) { ended.trySend(reason) }
                })
                client = c
                c.connect()
                ended.receive()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) { e }
            finally { patience?.cancel(); client?.close(); client = null; connection = null }
            problem = haProblem(reason, s.base)
            if (reason is HaSignInException) { status = Status.SIGN_IN; return }
            status = Status.UNREACHABLE
            if (wasLive) tries = 0
            while (nudge.tryReceive().isSuccess) Unit
            withTimeoutOrNull(WAITS[tries.coerceAtMost(WAITS.lastIndex)] * 1000L) { nudge.receive() }
            tries++
        }
    }
    private var connection: Any? = null
    private val WAITS = listOf(2, 5, 10, 30, 60)

    private fun arrange() {
        rooms = HaModel.rooms(entities.values, registry)
        scenes = HaModel.scenes(entities.values, registry).map { it.id }
    }

    /** Runs [action]. Anything with a question is refused until you have said yes to it. */
    fun run(action: HaAction, confirmed: Boolean = false, done: (String?) -> Unit) {
        if (action.question != null && !confirmed) { done("Please confirm first."); return }
        val c = client
        if (c == null || !live) { done("Home Assistant isn't connected right now."); return }
        c.call(action) { error -> scope.launch { done(error) } }
    }

    fun attempt(base: String) = HaAuth.Attempt(base)

    /** Finishes a sign-in from Home Assistant's own login page. Null when it worked. */
    suspend fun finish(attempt: HaAuth.Attempt, code: String): String? = try {
        val t = withContext(Dispatchers.IO) { auth.exchange(attempt, code) }
        if (t.refresh == null) "Home Assistant didn't give a lasting sign-in. Please try again."
        else { use(HaSignIn(attempt.base, t.refresh, true)); null }
    } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; haProblem(e, attempt.base) }

    /** Uses a long-lived token you made in Home Assistant. */
    suspend fun useToken(base: String, token: String) = use(HaSignIn(base, token.trim(), false))

    private suspend fun use(s: HaSignIn) {
        stop()
        withContext(Dispatchers.IO) { store?.save(s) }
        signIn = s; address = s.base; problem = ""; registry = HaRegistry(); entities.clear(); arrange()
        status = Status.CONNECTING
        start()
    }

    /** Forgets the sign-in here, and tells Home Assistant to cancel it when that is possible. */
    suspend fun signOut() {
        val s = signIn
        stop()
        signIn = null; address = ""; problem = ""; registry = HaRegistry(); entities.clear(); arrange()
        status = Status.NOT_SET_UP
        withContext(Dispatchers.IO) {
            store?.clear()
            if (s != null && s.refresh) runCatching { auth.revoke(s.base, s.secret) }
        }
    }

    /** Looks for Home Assistant on this Wi-Fi until the returned function is called. */
    fun look(ctx: Context): () -> Unit {
        val nsd = ctx.applicationContext.getSystemService(NsdManager::class.java) ?: return {}
        found.clear()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                runCatching { nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(i: NsdServiceInfo, code: Int) = Unit
                    override fun onServiceResolved(i: NsdServiceInfo) {
                        val ip = i.host?.hostAddress?.takeIf { ':' !in it } ?: return
                        // Found on the network, so not trusted: it only fills in the address, and must be a home address.
                        val ok = HaAddress.parse("http://$ip:${i.port}") as? HaAddress.Ok ?: return
                        scope.launch { if (ok.base !in found) found += ok.base }
                    }
                }) }
            }
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, code: Int) = Unit
            override fun onStopDiscoveryFailed(type: String, code: Int) = Unit
        }
        val started = runCatching { nsd.discoverServices("_home-assistant._tcp", NsdManager.PROTOCOL_DNS_SD, listener) }.isSuccess
        return { if (started) runCatching { nsd.stopServiceDiscovery(listener) } }
    }
}
