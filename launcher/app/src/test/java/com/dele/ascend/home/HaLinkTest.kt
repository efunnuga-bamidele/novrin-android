package com.dele.ascend.home

import com.dele.ascend.home.HaLink.Status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class HaLinkTest {
    private val thread = Executors.newSingleThreadExecutor() // stands in for the main thread
    private val scope = CoroutineScope(SupervisorJob() + thread.asCoroutineDispatcher())
    private val http = HaAuth.http()
    private val server = MockWebServer()
    @Volatile private var home = true
    private val link = on { HaLink(scope, http, listOf(50)) { home } }

    private fun <T> on(f: () -> T): T = thread.submit(Callable { f() }).get(5, TimeUnit.SECONDS)
    private fun wait(what: String, test: () -> Boolean) {
        repeat(250) { if (on(test)) return; Thread.sleep(20) }
        error("never happened: $what (now ${on { link.status }})")
    }
    private fun base() = "http://${server.hostName}:${server.port}"

    @After fun stop() { on { link.forget() }; scope.cancel(); http.dispatcher.cancelAll(); http.connectionPool.evictAll(); runCatching { server.shutdown() }; thread.shutdown() }

    @Test fun `comes back by itself when Home Assistant restarts`() {
        val first = Pretend(); val second = Pretend()
        server.enqueue(MockResponse().withWebSocketUpgrade(first)); server.enqueue(MockResponse().setResponseCode(502)); server.enqueue(MockResponse().withWebSocketUpgrade(second))
        on { link.use(HaSignIn(base(), "good", false)) }
        wait("live") { link.status == Status.LIVE && link.rooms.first().name == "Kitchen" }
        first.socket!!.close(1001, "restarting")
        wait("live again") { link.status == Status.LIVE && second.socket != null }
    }

    private fun <T> later(f: suspend () -> T): T = kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeout(5_000) { scope.async { f() }.await() } }

    @Test fun `reads the dashboard, and saves a new card on it`() {
        val pretend = Pretend()
        server.enqueue(MockResponse().withWebSocketUpgrade(pretend))
        on { link.use(HaSignIn(base(), "good", false)) }
        wait("the dashboard") { link.board?.views?.first()?.title == "Home" }
        // Changed elsewhere since it was read: that change must survive.
        pretend.board = pretend.board.replace("Lounge", "Living room")
        val card = org.json.JSONObject("""{"type":"tile","entity":"lock.front"}""")
        assertNull(later { link.edit { c -> HaBoard.add(c, HaBoard.spots(c).first(), card) } })
        assertEquals(setOf("light.a", "lock.front"), on { link.board!!.entities })
        assertEquals("Living room · Home", HaBoard.spots(org.json.JSONObject(pretend.board)).single().label)
        val before = pretend.board
        assertEquals("The dashboard was changed meanwhile. Please try again.", later { link.edit { false } })
        assertEquals(before, pretend.board)
    }

    @Test fun `someone who may not change the dashboard is told so`() {
        server.enqueue(MockResponse().withWebSocketUpgrade(Pretend(admin = false)))
        on { link.use(HaSignIn(base(), "good", false)) }
        wait("the dashboard") { link.board != null }
        assertEquals("Only a Home Assistant administrator can change the dashboard.", later { link.edit { true } })
    }

    @Test fun `camera pictures only come from your home, and only from the camera address`() {
        val asked = LinkedBlockingQueue<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path == "/api/websocket") return MockResponse().withWebSocketUpgrade(Pretend())
                asked += "${request.path} ${request.getHeader("Authorization")}"
                return if (request.path!!.contains("huge")) MockResponse().setBody(okio.Buffer().write(ByteArray(12_500_000))) else MockResponse().setBody("jpeg")
            }
        }
        on { link.use(HaSignIn(base(), "good", false)) }
        wait("live") { link.status == Status.LIVE }
        assertEquals("jpeg", later { link.picture("/api/camera_proxy/camera.a?token=t") }?.decodeToString())
        assertEquals("/api/camera_proxy/camera.a?token=t null", asked.poll())
        assertNull(later { link.picture("@elsewhere.example/x") })
        assertNull(later { link.picture("/api/camera_proxy/huge") }); asked.poll()
        home = false
        assertNull(later { link.picture("/api/camera_proxy/camera.a?token=t") })
        assertNull("nothing was sent", asked.poll())
    }

    @Test fun `an old attempt that ends late leaves the new connection alone`() {
        val slow = CountDownLatch(1); val asked = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path != "/auth/token") return MockResponse().withWebSocketUpgrade(Pretend())
                if (asked.incrementAndGet() == 1) slow.await(5, TimeUnit.SECONDS)
                return MockResponse().setBody("""{"access_token":"good","expires_in":1800}""")
            }
        }
        on { link.use(HaSignIn(base(), "R", true)) }
        wait("first attempt is under way") { asked.get() == 1 }
        on { link.stop(); link.start() }
        wait("live") { link.status == Status.LIVE }
        slow.countDown()
        Thread.sleep(300)
        val answers = LinkedBlockingQueue<String>()
        on { link.run(HaAction("light", "turn_on", "light.a")) { answers += it ?: "worked" } }
        assertEquals("worked", answers.poll(5, TimeUnit.SECONDS))
    }

    /** Holds the first sign-in back until [slow], then answers it with [late]. Everything else works. */
    private fun holdFirst(slow: CountDownLatch, asked: AtomicInteger, late: MockResponse) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path != "/auth/token") return MockResponse().withWebSocketUpgrade(Pretend())
                if (asked.incrementAndGet() == 1) { slow.await(5, TimeUnit.SECONDS); return late }
                return MockResponse().setBody("""{"access_token":"good","expires_in":1800}""")
            }
        }
    }

    @Test fun `an old attempt that is refused late changes nothing`() {
        val slow = CountDownLatch(1); val asked = AtomicInteger()
        holdFirst(slow, asked, MockResponse().setResponseCode(400))
        on { link.use(HaSignIn(base(), "R", true)) }
        wait("first attempt is under way") { asked.get() == 1 }
        on { link.stop(); link.start() }
        wait("live") { link.status == Status.LIVE }
        slow.countDown(); Thread.sleep(300)
        assertEquals(Status.LIVE, on { link.status })
    }

    @Test fun `after disconnecting, a late failure doesn't bring it back`() {
        val slow = CountDownLatch(1); val asked = AtomicInteger()
        holdFirst(slow, asked, MockResponse().setResponseCode(500))
        on { link.use(HaSignIn(base(), "R", true)) }
        wait("first attempt is under way") { asked.get() == 1 }
        on { link.forget() }
        slow.countDown(); Thread.sleep(300)
        assertEquals(Status.NOT_SET_UP, on { link.status })
    }

    @Test fun `nothing is sent on a network that isn't home`() {
        home = false
        on { link.use(HaSignIn(base(), "good", false)) }
        Thread.sleep(200)
        assertEquals(Status.OTHER_NETWORK, on { link.status })
        assertEquals(0, server.requestCount)
    }

    @Test fun `moving to another network stops it, coming home starts it`() {
        val first = Pretend()
        server.enqueue(MockResponse().withWebSocketUpgrade(first)); server.enqueue(MockResponse().withWebSocketUpgrade(Pretend()))
        on { link.use(HaSignIn(base(), "good", false)) }
        wait("live") { link.status == Status.LIVE }
        home = false
        first.socket!!.close(1001, "wi-fi changed")
        wait("noticed") { link.status == Status.OTHER_NETWORK }
        Thread.sleep(200)
        assertEquals(1, server.requestCount)
        home = true
        on { link.start() }
        wait("live again") { link.status == Status.LIVE }
    }

    @Test fun `something that doesn't act like Home Assistant never gets the sign-in`() {
        server.dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest) = MockResponse().setBody("router login") }
        on { link.use(HaSignIn(base(), "R", true)) }
        wait("refused") { link.status == Status.UNREACHABLE }
        repeat(server.requestCount) { assertEquals("/api/websocket", server.takeRequest().path) }
    }

    @Test fun `a question must be answered before anything is sent`() {
        val home = Pretend()
        server.enqueue(MockResponse().withWebSocketUpgrade(home))
        on { link.use(HaSignIn(base(), "good", false)) }
        wait("live") { link.status == Status.LIVE }
        val answers = LinkedBlockingQueue<String>()
        val unlock = on { HaModel.tap(link.entities["lock.front"]!!)!! }
        on { link.run(unlock) { answers += it ?: "worked" } }
        assertEquals("Please confirm first.", answers.poll(2, TimeUnit.SECONDS))
        assertNull(home.calls.poll(300, TimeUnit.MILLISECONDS))
        on { link.run(unlock, confirmed = true) { answers += it ?: "worked" } }
        assertEquals("unlock", home.calls.poll(5, TimeUnit.SECONDS)!!.getString("service"))
    }
}
