package com.dele.ascend.home

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dele.ascend.home.HaLink.Status
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** My Home: the live picture of your Home Assistant, shared by the home card, the My Home page and standby. */
object HomeAssistant {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val http by lazy { HaAuth.http() }
    private val auth by lazy { HaAuth(http) }
    private val link by lazy { HaLink(scope, http, atHome = ::atHome) }
    private var app: Context? = null
    private var store: HaStore? = null
    private var signIn: HaSignIn? = null
    private var leaving: Job? = null

    val status: Status get() = link.status
    /** Why it can't be reached, or why you need to sign in again. */
    val problem: String get() = link.problem
    val entities get() = link.entities
    val rooms get() = link.rooms
    val scenes get() = link.scenes
    val linked: Boolean get() = status != Status.NOT_SET_UP
    val live: Boolean get() = status == Status.LIVE
    var address by mutableStateOf(""); private set
    /** Home Assistants that announce themselves on this Wi-Fi. */
    val found = mutableStateListOf<String>()

    /** The home screen is showing: connect, and stay connected. */
    fun onVisible(ctx: Context) {
        app = ctx.applicationContext
        leaving?.cancel()
        val s = store ?: HaStore(ctx).also { store = it }
        if (signIn == null) s.load()?.let { signIn = it; address = it.base; link.use(it) }
        else retry()
        watch(ctx.applicationContext)
    }

    /** Another app is in front: let go after a minute, so the tablet can rest. */
    fun onHidden() {
        leaving?.cancel()
        leaving = scope.launch { delay(60_000); unwatch(); link.stop() }
    }

    /** The Wi-Fi came, went or changed: connect, or let go. */
    private val changes = object : ConnectivityManager.NetworkCallback() {
        override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) = look()
        override fun onLost(network: Network) = look()
        private fun look() { scope.launch { onNetwork = networkNow().isNotEmpty(); if (watching) link.start() } }
    }
    private var watching = false
    /** On Wi-Fi or a cable. */
    var onNetwork by mutableStateOf(false); private set

    private fun watch(ctx: Context) {
        onNetwork = networkNow().isNotEmpty()
        if (watching) return
        watching = runCatching {
            ctx.getSystemService(ConnectivityManager::class.java).registerNetworkCallback(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), changes)
        }.isSuccess
    }

    private fun unwatch() {
        if (!watching) return
        watching = false
        runCatching { app?.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(changes) }
    }

    /** Try again now, instead of waiting for the next try. */
    fun retry() = link.start()

    /** You said this network is fine too: remember it and connect. */
    fun trustThisNetwork() {
        val here = networkNow().ifEmpty { return }
        val s = signIn?.copy(network = here) ?: return
        signIn = s
        scope.launch { withContext(Dispatchers.IO) { store?.save(s) }; link.use(s) }
    }

    /**
     * A plain http address is only used on the network where you signed in. Another Wi-Fi can have something else
     * at the same address, and it would be handed your sign-in. An https address proves who it is, so it works anywhere.
     */
    private fun atHome(s: HaSignIn) = s.base.startsWith("https://") || (s.network.isNotEmpty() && s.network == networkNow())

    /** What this Wi-Fi or cable network looks like: its router, name servers and local name. Works under a VPN too. */
    private fun networkNow(): String = runCatching {
        val cm = app!!.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        cm.allNetworks.firstNotNullOfOrNull { n ->
            val c = cm.getNetworkCapabilities(n) ?: return@firstNotNullOfOrNull null
            val local = c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            if (!local || c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return@firstNotNullOfOrNull null
            val p = cm.getLinkProperties(n) ?: return@firstNotNullOfOrNull null
            val v4 = p.dnsServers.mapNotNull { it.hostAddress }.filter { ':' !in it }.sorted()
            val router = p.routes.filter { it.isDefaultRoute }.mapNotNull { it.gateway?.hostAddress }.filter { ':' !in it }.sorted()
            "$router $v4 ${p.domains.orEmpty()}"
        }
    }.getOrNull().orEmpty()

    fun run(action: HaAction, confirmed: Boolean = false, done: (String?) -> Unit) = link.run(action, confirmed, done)

    fun attempt(base: String) = HaAuth.Attempt(base)

    /** Finishes a sign-in from Home Assistant's own login page. Null when it worked. */
    suspend fun finish(attempt: HaAuth.Attempt, code: String): String? = try {
        val t = withContext(Dispatchers.IO) { auth.exchange(attempt, code) }
        if (t.refresh == null) "Home Assistant didn't give a lasting sign-in. Please try again."
        else { use(HaSignIn(attempt.base, t.refresh, true, networkNow())); null }
    } catch (e: Exception) { if (e is CancellationException) throw e; haProblem(e, attempt.base) }

    /** Uses a long-lived token you made in Home Assistant. */
    suspend fun useToken(base: String, token: String) = use(HaSignIn(base, token.trim(), false, networkNow()))

    private suspend fun use(s: HaSignIn) {
        withContext(Dispatchers.IO) { store?.save(s) }
        signIn = s; address = s.base
        link.use(s)
    }

    /** Forgets the sign-in here first, then asks Home Assistant to cancel it. It finishes even if you leave the page. */
    fun signOut() {
        val s = signIn
        store?.clear()
        signIn = null; address = ""
        val home = s != null && atHome(s)
        link.forget()
        if (s != null && s.refresh && home) scope.launch(Dispatchers.IO) { runCatching { auth.revoke(s.base, s.secret) } }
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
