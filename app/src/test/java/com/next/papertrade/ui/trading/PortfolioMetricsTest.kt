package com.next.papertrade.ui.trading

import com.next.papertrade.domain.model.Trade
import com.next.papertrade.domain.model.TradeSide
import com.next.papertrade.domain.model.Wallet
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

class PortfolioMetricsTest {
    @Test fun initialWalletDoesNotNeedAMarketPrice() {
        val metrics = PortfolioMetrics.from(Wallet(BigDecimal("10000.00"), BigDecimal.ZERO), null)
        assertDecimal("10000.00", metrics.total)
        assertDecimal("0", metrics.netChange)
        assertDecimal("0", metrics.btcValue)
        assertEquals(0f, metrics.btcFraction!!, 0f)
    }

    @Test fun calculatesPositiveChangeAndAllocation() {
        val metrics = PortfolioMetrics.from(Wallet(BigDecimal("9000"), BigDecimal("0.02")), BigDecimal("60000"))
        assertDecimal("10200", metrics.total)
        assertDecimal("1200", metrics.btcValue)
        assertDecimal("200", metrics.netChange)
        assertDecimal("2", metrics.netChangePercent)
        assertEquals(1200f / 10200f, metrics.btcFraction!!, 0.000001f)
    }

    @Test fun calculatesLossWithoutRoundingMoneyInternally() {
        val metrics = PortfolioMetrics.from(Wallet(BigDecimal("9000.12345678"), BigDecimal("0.01")), BigDecimal("60000.25"))
        assertDecimal("9600.12595678", metrics.total)
        assertDecimal("-399.87404322", metrics.netChange)
        assertDecimal("-3.9987", metrics.netChangePercent)
    }

    @Test fun missingOrInvalidPriceDoesNotValueBitcoinAtZero() {
        val wallet = Wallet(BigDecimal("9000"), BigDecimal("0.01"))
        for (price in listOf(null, BigDecimal.ZERO, BigDecimal("-1"))) {
            val metrics = PortfolioMetrics.from(wallet, price)
            assertNull(metrics.total)
            assertNull(metrics.btcValue)
            assertNull(metrics.netChange)
            assertNull(metrics.netChangePercent)
            assertNull(metrics.btcFraction)
        }
    }

    @Test fun allBitcoinAndZeroPortfolioAreHandled() {
        val allBtc = PortfolioMetrics.from(Wallet(BigDecimal.ZERO, BigDecimal("0.1")), BigDecimal("60000"))
        assertEquals(1f, allBtc.btcFraction!!, 0f)
        val empty = PortfolioMetrics.from(Wallet(BigDecimal.ZERO, BigDecimal.ZERO), null)
        assertDecimal("0", empty.total)
        assertNull(empty.btcFraction)
    }

    @Test fun filtersKeepOriginalChronologicalOrder() {
        val trades = listOf(trade(3, TradeSide.BUY), trade(2, TradeSide.SELL), trade(1, TradeSide.BUY))
        assertEquals(listOf(3L, 2L, 1L), TradeFilter.ALL.apply(trades).map { it.id })
        assertEquals(listOf(3L, 1L), TradeFilter.BUY.apply(trades).map { it.id })
        assertEquals(listOf(2L), TradeFilter.SELL.apply(trades).map { it.id })
        assertTrue(TradeFilter.SELL.apply(emptyList()).isEmpty())
    }

    @Test fun displayFormattingPreservesTinyTradeMeaning() {
        assertEquals("Less than $0.01", tradeUsd(BigDecimal("0.0006")))
        assertEquals("+$200.00", signedUsd(BigDecimal("200")))
        assertEquals("-2.00%", signedPercent(BigDecimal("-2")))
        assertEquals("+2.00%", signedPercent(BigDecimal("2")))
    }

    @Test fun executionPricesShowGroupingAndPreservePrecision() {
        assertEquals("$58,895.30 / BTC", executionPriceText(BigDecimal("58895.3")))
        assertEquals("$60,002.12345678 / BTC", executionPriceText(BigDecimal("60002.12345678")))
    }

    private fun trade(id: Long, side: TradeSide) = Trade(id, side, BigDecimal("0.01"), BigDecimal("60000"), BigDecimal("600"), id)

    private fun assertDecimal(expected: String, actual: BigDecimal?) {
        assertNotNull(actual)
        assertEquals(0, BigDecimal(expected).compareTo(actual!!))
    }
}
