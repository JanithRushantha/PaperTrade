package com.next.papertrade.data.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class MarketRetryPolicyTest {
    @Test fun binanceRateLimitUsesSecondsAndConservativeFallbacks() {
        assertEquals(12_000L, MarketRetryPolicy.rateLimitMillis(429, "12"))
        assertEquals(259_200_000L, MarketRetryPolicy.rateLimitMillis(418, "259200"))
        assertEquals(60_000L, MarketRetryPolicy.rateLimitMillis(429, null))
        assertEquals(300_000L, MarketRetryPolicy.rateLimitMillis(418, "-1"))
        assertEquals(60_000L, MarketRetryPolicy.rateLimitMillis(429, "invalid"))
        assertEquals(1_000L, MarketRetryPolicy.rateLimitMillis(429, "0"))
        assertNull(MarketRetryPolicy.rateLimitMillis(500, "30"))
        assertTrue(MarketRetryPolicy.rateLimitMillis(418, Long.MAX_VALUE.toString())!! > 0L)
    }

    @Test fun longerServerWaitWinsAndCannotBeShortenedByAnotherResponse() {
        var now = 1_000L
        val gate = MarketRequestGate { now }
        assertEquals(0L, gate.remainingMillis())
        assertTrue(gate.recordResponse(429, "20").limited)
        now += 3_000L
        gate.recordResponse(429, "2")
        assertEquals(17_000L, gate.remainingMillis())
        gate.recordResponse(418, "60")
        assertEquals(60_000L, gate.remainingMillis())
        assertFalse(gate.recordResponse(500, null).limited)
        now += 60_000L
        assertEquals(0L, gate.remainingMillis())
    }

    @Test fun cancellingWaitDoesNotClearSharedCooldown() = runBlocking {
        var now = 0L
        val gate = MarketRequestGate { now }
        gate.deferFor(10_000L)
        var passed = false
        val wait = launch(start = CoroutineStart.UNDISPATCHED) {
            gate.awaitReady()
            passed = true
        }
        assertFalse(passed)
        wait.cancelAndJoin()
        assertEquals(10_000L, gate.remainingMillis())
        now = 10_000L
        gate.awaitReady()
        assertEquals(0L, gate.remainingMillis())
    }

    @Test fun exponentialBackoffAndJitterRemainBounded() {
        val random = Random(19)
        var base = MarketRetryPolicy.INITIAL_DELAY
        repeat(100) {
            val actual = MarketRetryPolicy.jitteredDelay(base, random)
            assertTrue(actual in 1_000L..30_000L)
            assertTrue(actual >= base * 3 / 4)
            assertTrue(actual <= base * 5 / 4)
            base = MarketRetryPolicy.nextDelay(base)
        }
        assertEquals(30_000L, base)
    }

    @Test fun historyRetryRecoversWithoutAWebSocketReconnect() = runBlocking {
        var attempts = 0
        val delays = mutableListOf<Long>()
        MarketRetryPolicy.retryHistory(
            load = { ++attempts == 4 },
            pause = { delays.add(it) },
            random = Random(6)
        )
        assertEquals(4, attempts)
        assertEquals(3, delays.size)
        assertTrue(delays[0] in 1_000L..1_250L)
        assertTrue(delays[1] in 1_500L..2_500L)
        assertTrue(delays[2] in 3_000L..5_000L)
    }

    @Test fun historyRetryPropagatesCancellation() = runBlocking {
        var attempts = 0
        val result = runCatching {
            MarketRetryPolicy.retryHistory(load = { attempts++; false },
                pause = { throw CancellationException("session stopped") })
        }
        assertTrue(result.exceptionOrNull() is CancellationException)
        assertEquals(1, attempts)
    }
}
