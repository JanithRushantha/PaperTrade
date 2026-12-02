package com.next.papertrade.data.remote

import kotlinx.coroutines.delay
import java.io.IOException
import kotlin.random.Random

/** Binance Retry-After is in seconds. Conservative fallbacks cover missing/invalid headers. */
internal object MarketRetryPolicy {
    const val INITIAL_DELAY = 1_000L
    const val MAX_DELAY = 30_000L
    const val MANUAL_COOLDOWN = 5_000L

    fun rateLimitMillis(code: Int, retryAfter: String?): Long? {
        if (code != 429 && code != 418) return null
        val fallback = if (code == 418) 300_000L else 60_000L
        val seconds = retryAfter?.trim()?.toLongOrNull()?.takeIf { it >= 0 } ?: return fallback
        return (seconds.coerceAtMost(Long.MAX_VALUE / 1_000L) * 1_000L).coerceAtLeast(1_000L)
    }

    /** Only retries failed history loads; cancellation propagates to the owning session. */
    suspend fun retryHistory(
        load: suspend () -> Boolean,
        pause: suspend (Long) -> Unit = { delay(it) },
        random: Random = Random.Default
    ) {
        var base = INITIAL_DELAY
        while (!load()) {
            pause(jitteredDelay(base, random))
            base = nextDelay(base)
        }
    }

    fun nextDelay(base: Long): Long = (base.coerceIn(INITIAL_DELAY, MAX_DELAY) * 2).coerceAtMost(MAX_DELAY)

    // Randomized jitter around the nominal delay, with a lower bound to avoid rapid reconnect loops.
    fun jitteredDelay(base: Long, random: Random = Random.Default): Long {
        val bounded = base.coerceIn(INITIAL_DELAY, MAX_DELAY)
        return random.nextLong((bounded * 3 / 4).coerceAtLeast(INITIAL_DELAY),
            (bounded * 5 / 4).coerceAtMost(MAX_DELAY) + 1)
    }
}

internal class MarketHttpException(val code: Int, val limited: Boolean) : IOException("Market HTTP $code")

/** One process-scoped gate shared by REST and new socket handshakes. Already-open sockets are unaffected. */
internal class MarketRequestGate(private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000L }) {
    private var startedAt = 0L
    private var duration = 0L

    @Synchronized
    fun remainingMillis(): Long {
        if (duration == 0L) return 0L
        val elapsed = (nowMillis() - startedAt).coerceAtLeast(0L)
        return (duration - elapsed).coerceAtLeast(0L)
    }

    @Synchronized
    fun deferFor(millis: Long) {
        if (millis <= remainingMillis()) return
        startedAt = nowMillis()
        duration = millis
    }

    fun recordResponse(code: Int, retryAfter: String?): MarketHttpException {
        val wait = MarketRetryPolicy.rateLimitMillis(code, retryAfter)
        if (wait != null) deferFor(wait)
        return MarketHttpException(code, wait != null)
    }

    suspend fun awaitReady() {
        while (true) {
            val remaining = remainingMillis()
            if (remaining == 0L) return
            // Recheck if another response extended the deadline while suspended.
            delay(remaining.coerceAtMost(60_000L))
        }
    }
}
