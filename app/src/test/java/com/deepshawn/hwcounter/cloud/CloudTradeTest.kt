package com.deepshawn.hwcounter.cloud

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

internal fun reply(code: Int, text: String): MockResponse =
    MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(text)

internal fun localServer(handle: (RecordedRequest) -> MockResponse, test: suspend (String) -> Unit) {
    MockWebServer().use { server ->
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = handle(request)
        }
        server.start()
        runBlocking { test(server.url("/").toString().trimEnd('/')) }
    }
}

class CloudTradeTest {
    private val tokenReply = """{"access_token":"fresh","refresh_token":"r2","expires_in":3600,"user":{"id":"member1","email":"test@member.hwcounter.invalid"}}"""
    private val expired = Session("old", "r1", 0, "member1", "test@member.hwcounter.invalid")
    private val valid = expired.copy(expiresAt = Long.MAX_VALUE)

    @Test fun parallelTradingReadsRotateTheTokenOnce() {
        val rotations = AtomicInteger()
        val bearerTokens = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val session = AtomicReference<Session?>(expired)
        localServer({ ex ->
            if (ex.requestUrl?.encodedPath == "/auth/v1/token") {
                rotations.incrementAndGet()
                Thread.sleep(100)
                reply(200, tokenReply)
            } else {
                bearerTokens.add(ex.getHeader("Authorization"))
                reply(200, "[]")
            }
        }) { url ->
            val c = CloudClient(session::get, session::set, url)
            coroutineScope { List(6) { async { Trade.prices(c) } }.awaitAll() }
            assertEquals(1, rotations.get())
            assertEquals(List(6) { "Bearer fresh" }, bearerTokens.toList())
            assertEquals("r2", session.get()?.refreshToken)
        }
    }

    @Test fun refreshErrorsRemainDistinctFromTradeResults() {
        val session = AtomicReference<Session?>(expired)
        val orderRequests = AtomicInteger()
        val status = AtomicInteger(429)
        localServer({ ex ->
            if (ex.requestUrl?.encodedPath != "/auth/v1/token") orderRequests.incrementAndGet()
            reply(status.get(), if (status.get() == 400) """{"error_code":"refresh_token_not_found"}""" else "{}")
        }) { url ->
            val c = CloudClient(session::get, session::set, url)
            for (code in listOf(429, 503, 400)) {
                status.set(code)
                val e = runCatching { Trade.place(c, "A:test", "buy", 2, null) }.exceptionOrNull()
                assertTrue(e is CloudException)
                assertEquals(if (code == 400) 401 else code, (e as CloudException).status)
                assertEquals(if (code == 400) null else expired, session.get())
            }
            assertEquals(0, orderRequests.get())
        }
    }

    @Test fun aLateRefreshCannotRestoreTheSessionAfterSignOut() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val session = AtomicReference<Session?>(expired)
        val orders = AtomicInteger()
        localServer({ ex ->
            when (ex.requestUrl?.encodedPath) {
                "/auth/v1/token" -> {
                    started.countDown()
                    release.await(5, TimeUnit.SECONDS)
                    reply(200, tokenReply)
                }
                "/auth/v1/logout" -> reply(200, "{}")
                else -> { orders.incrementAndGet(); reply(200, "{}") }
            }
        }) { url ->
            val c = CloudClient(session::get, session::set, url)
            coroutineScope {
                val attempt = async(kotlinx.coroutines.Dispatchers.Default) {
                    runCatching { Trade.place(c, "A:test", "buy", 1, null) }.exceptionOrNull()
                }
                try {
                    assertTrue(started.await(5, TimeUnit.SECONDS))
                    c.signOut()
                } finally { release.countDown() }
                assertTrue(attempt.await() is CloudException)
            }
            assertNull(session.get())
            assertEquals(0, orders.get())
        }
    }

    @Test fun anOrderFromAPreviousAccountNeverReachesTheServer() {
        val requests = AtomicInteger()
        localServer({ requests.incrementAndGet(); reply(200, """{"status":"filled"}""") }) { url ->
            val client = CloudClient({ valid }, {}, url)
            val failure = runCatching { Trade.place(client, "C:test", "sell", 1, null, "previous-user") }.exceptionOrNull()
            assertTrue(failure is CloudException && failure.status == 401)
            assertEquals(0, requests.get())
        }
    }

    @Test fun ordersUseServerOutcomesAndNeverReplayOnLostReplies() {
        val requests = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val replies = listOf(
            200 to """{"id":1,"status":"filled","price":6.75}""",
            200 to """{"id":2,"status":"open"}""",
            200 to """{"id":3,"status":"cancelled","reason":"模拟币不足"}""",
            400 to """{"message":"没有这只股票或已停牌"}""",
            504 to "{}",
            200 to "{",
            200 to """{"status":"unrecognised"}""",
            0 to "",
        )
        val index = AtomicInteger()
        localServer({ ex ->
            requests.add(ex.body.readUtf8())
            val (code, text) = replies.getOrElse(index.getAndIncrement()) { 500 to "{}" }
            if (code == 0) MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST) else reply(code, text)
        }) { url ->
            val c = CloudClient({ valid }, {}, url)
            assertEquals(Trade.PlaceResult("filled", 6.75, ""), Trade.place(c, "A:test", "buy", 1, null))
            assertEquals("open", Trade.place(c, "A:test", "sell", 3, 7.0).status)
            assertEquals("模拟币不足", Trade.place(c, "A:test", "buy", 3, null).reason)
            val refusal = runCatching { Trade.place(c, "A:test", "sell", 2, null) }.exceptionOrNull()
            assertTrue(refusal is CloudException && refusal.status == 400)
            repeat(4) {
                val e = runCatching { Trade.place(c, "A:test", "buy", 1, null) }.exceptionOrNull()
                assertTrue("expected unknown result, got $e", e is OrderOutcomeUnknownException)
            }
            assertEquals(replies.size, requests.size)
            assertTrue(requests.elementAt(1).contains(""""p_side":"sell""""))
            assertTrue(requests.elementAt(1).contains(""""p_limit":7.0"""))
        }
    }
}
