package com.next.papertrade.domain

import com.next.papertrade.domain.model.MarketTick
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

class MarketFreshnessTest {
    private fun tick(time: Long, id: Long) = MarketTick(BigDecimal("60000.25"), time, id)
    private val now = 100_000L

    @Test fun freshExchangeTimestampAccepted() {
        assertEquals(2000L, MarketFreshness.exchangeAge(tick(now - 2000, 10), null, now))
        assertEquals(10000L, MarketFreshness.exchangeAge(tick(now - 10000, 10), null, now))
    }

    @Test fun delayedAndFarFutureMessagesRejected() {
        assertNull(MarketFreshness.exchangeAge(tick(now - 10001, 10), null, now))
        assertNull(MarketFreshness.exchangeAge(tick(now + 30001, 10), null, now))
        assertEquals(0L, MarketFreshness.exchangeAge(tick(now + 1000, 10), null, now))
    }

    @Test fun duplicateAndOutOfOrderTradesRejected() {
        val previous = tick(now - 500, 10)
        assertNull(MarketFreshness.exchangeAge(tick(now - 500, 10), previous, now))
        assertNull(MarketFreshness.exchangeAge(tick(now - 100, 9), previous, now))
        assertNull(MarketFreshness.exchangeAge(tick(now - 600, 11), previous, now))
        assertEquals(500L, MarketFreshness.exchangeAge(tick(now - 500, 11), previous, now))
    }

    @Test fun timeAlreadySpentInTransitReducesExecutionWindow() {
        assertTrue(MarketFreshness.isFresh(2000L, 9000L, 3000L))
        assertFalse(MarketFreshness.isFresh(2000L, 9001L, 3000L))
    }

    @Test fun invalidReceiptTimesRejected() {
        assertFalse(MarketFreshness.isFresh(-1L, 0L, 0L))
        assertFalse(MarketFreshness.isFresh(2000L, 1999L, 0L))
        assertFalse(MarketFreshness.isFresh(2000L, 2000L, 10001L))
    }
}
