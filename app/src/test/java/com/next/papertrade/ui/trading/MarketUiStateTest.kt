package com.next.papertrade.ui.trading

import com.next.papertrade.domain.model.Candle
import com.next.papertrade.domain.model.MarketTick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class MarketUiStateTest {
    private val price = BigDecimal("60000.25")
    private val state = MarketUiState(
        latestTick = MarketTick(price, 1000L, 1L),
        lastTickReceivedAt = 2000L,
        connection = ConnectionState.LIVE
    )

    @Test fun freshTickIsAvailableForExecution() {
        assertEquals(price, state.livePriceAt(2500L))
        assertEquals(price, state.livePriceAt(2000L + MAX_TICK_AGE_MILLIS))
    }

    @Test fun staleTickRejectedEvenBeforeMonitorUpdatesStatus() {
        assertNull(state.livePriceAt(2000L + MAX_TICK_AGE_MILLIS + 1))
        assertNull(state.livePriceAt(1999L))
    }

    @Test fun anyNonLiveStateRejectsOrders() {
        ConnectionState.values().filter { it != ConnectionState.LIVE }.forEach {
            assertNull(state.copy(connection = it).livePriceAt(2500L))
        }
    }

    @Test fun cachedQuoteValuesWalletButNeverAllowsExecution() {
        val cached = state.latestTick!!
        val offline = MarketUiState(cachedTick = cached, connection = ConnectionState.RECONNECTING)
        assertEquals(cached, offline.valuationTick)
        assertNull(offline.liveTickAt(2500L))
        assertNull(offline.copy(connection = ConnectionState.LIVE, lastTickReceivedAt = 2000L).livePriceAt(2500L))
    }

    @Test fun liveQuoteReplacesCachedValuation() {
        val cached = MarketTick(BigDecimal("59900"), 500L, 0L)
        assertEquals(state.latestTick, state.copy(cachedTick = cached).valuationTick)
    }

    @Test fun exchangeDelayCountsTowardExecutionFreshness() {
        val delayed = state.copy(lastTickExchangeAgeMillis = 9000L)
        assertEquals(price, delayed.livePriceAt(3000L))
        assertNull(delayed.livePriceAt(3001L))
    }

    @Test fun historicalPriceIsNeverAnExecutionPrice() {
        val historical = Candle(1, price, price, price, price, 2)
        assertNull(state.copy(latestTick = null, candles = listOf(historical)).livePriceAt(2500L))
        assertNull(state.copy(lastTickReceivedAt = null).livePriceAt(2500L))
    }
}
