package com.dele.ascend.home

import com.dele.ascend.home.HaLink.Status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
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
