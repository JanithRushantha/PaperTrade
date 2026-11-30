package com.next.papertrade.domain

import com.next.papertrade.domain.model.MarketTick

/** Monotonic receipt time protects against clock changes after a quote is accepted. */
internal object MarketFreshness {
    const val MAX_AGE_MILLIS = 10_000L
    private const val FUTURE_TOLERANCE_MILLIS = 30_000L

    // Exchange timestamps catch delayed/replayed messages even when the socket is responsive.
    // A badly misconfigured device clock fails closed; automatic device time is recommended.
    fun exchangeAge(tick: MarketTick, previous: MarketTick?, wallNowMillis: Long): Long? {
        if (previous != null && (tick.tradeId <= previous.tradeId || tick.tradeTimeMillis < previous.tradeTimeMillis)) return null
        return eventAge(tick.tradeTimeMillis, wallNowMillis)
    }

    fun eventAge(eventTimeMillis: Long, wallNowMillis: Long): Long? {
        if (wallNowMillis < 0 || eventTimeMillis < 0) return null
        val age = wallNowMillis - eventTimeMillis
        if (age !in -FUTURE_TOLERANCE_MILLIS..MAX_AGE_MILLIS) return null
        return age.coerceAtLeast(0L)
    }

    fun isFresh(receivedAt: Long, now: Long, exchangeAge: Long): Boolean {
        if (receivedAt < 0 || now < receivedAt || exchangeAge !in 0L..MAX_AGE_MILLIS) return false
        return now - receivedAt <= MAX_AGE_MILLIS - exchangeAge
    }
}
