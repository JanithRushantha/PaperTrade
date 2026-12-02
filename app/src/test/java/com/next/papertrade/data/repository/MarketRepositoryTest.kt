package com.next.papertrade.data.repository

import com.next.papertrade.data.remote.MarketHttpException
import com.next.papertrade.data.remote.MarketRequestGate
import com.next.papertrade.data.remote.MarketRetryPolicy
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.math.BigDecimal

/** Local fixtures only: no Binance requests, credentials or internet dependency. */
class MarketRepositoryTest {
    @Test fun rateLimitBlocksNewRequestsUntilServerDeadline() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setResponseCode(429).addHeader("Retry-After", "12"))
            server.enqueue(MockResponse().setBody(HISTORY))
            var now = 0L
            val gate = MarketRequestGate { now }
            val repo = repository(server, gate)
            val failure = runCatching { withTimeout(5_000L) { repo.loadCandles() } }.exceptionOrNull()
            assertTrue(failure is MarketHttpException && failure.code == 429 && failure.limited)
            assertEquals(12_000L, repo.rateLimitRemainingMillis())
            val waiting = launch(start = CoroutineStart.UNDISPATCHED) { repo.loadCandles() }
            assertEquals(1, server.requestCount)
            waiting.cancelAndJoin()
            assertEquals(12_000L, repo.rateLimitRemainingMillis())
            now = 12_000L
            assertEquals(1, withTimeout(5_000L) { repo.loadCandles() }.size)
            assertEquals(2, server.requestCount)
        }
    }

    @Test fun historyRecoversAfterServerFailureWithoutSocketReconnect() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setResponseCode(500))
            server.enqueue(MockResponse().setBody(HISTORY))
            val repo = repository(server)
            var count = 0
            MarketRetryPolicy.retryHistory(load = {
                try {
                    count = withTimeout(5_000L) { repo.loadCandles() }.size
                    true
                } catch (e: IOException) { false }
            }, pause = {})
            assertEquals(1, count)
            assertEquals(2, server.requestCount)
        }
    }

    @Test fun oversizedRestBodyAndFutureHistoryAreRejected() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setBody(" ".repeat(262_145)))
            server.enqueue(MockResponse().setBody(HISTORY.replace("1795971540000", "1795975140000")
                .replace("1795971599999", "1795975199999")))
            val repo = repository(server)
            repeat(2) {
                assertTrue(runCatching { withTimeout(5_000L) { repo.loadCandles() } }.exceptionOrNull() is IOException)
            }
        }
    }

    @Test fun malformedWebSocketMessagesDoNotCrashOrBecomeQuotes() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send("not json")
                    webSocket.send("""{"e":"trade","s":"BTCUSDT","p":"1e999999","T":1795971540100,"t":1}""")
                    webSocket.send("""{"e":"trade","s":"BTCUSDT","p":"60123.45678901","T":1795971540200,"t":2}""")
                }
            }))
            val tick = withTimeout(5_000L) { repository(server).observeTrades().first() }
            assertEquals(2L, tick.tradeId)
            assertEquals(BigDecimal("60123.45678901"), tick.price)
        }
    }

    @Test fun failedWebSocketHandshakeSharesRateLimitGateWithRest() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setResponseCode(418).addHeader("Retry-After", "90"))
            val gate = MarketRequestGate { 0L }
            val repo = repository(server, gate)
            val failure = runCatching { withTimeout(5_000L) { repo.observeTrades().first() } }.exceptionOrNull()
            assertTrue(failure is MarketHttpException && failure.code == 418)
            assertEquals(90_000L, repo.rateLimitRemainingMillis())
            val waiting = launch(start = CoroutineStart.UNDISPATCHED) { repo.loadCandles() }
            assertEquals(1, server.requestCount)
            waiting.cancelAndJoin()
        }
    }

    private fun repository(server: MockWebServer, gate: MarketRequestGate = MarketRequestGate()) = MarketRepository(
        client = OkHttpClient(), candlesUrl = server.url("/klines").toString(),
        tradesUrl = server.url("/trades").toString(), requestGate = gate,
        wallNowMillis = { 1795971600000L }
    )

    private companion object {
        const val HISTORY = """[[1795971540000,"60104.58","60116.15","60104.57","60114.94","4.24",1795971599999]]"""
    }
}
