package com.next.papertrade.domain

import com.next.papertrade.domain.model.TradeRejection
import com.next.papertrade.domain.model.TradeResult
import com.next.papertrade.domain.model.TradeSide
import com.next.papertrade.domain.model.Wallet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class TradingEngineTest {
    private val initial = Wallet(BigDecimal("10000.00"), BigDecimal.ZERO)
    private val price = BigDecimal("60000.25")

    @Test
    fun buyUsesExactPriceAndPreservesValueAtExecutionPrice() {
        val filled = TradingEngine.execute(initial, TradeSide.BUY, "0.01", price, 1000) as TradeResult.Filled
        assertDecimal("9399.9975", filled.wallet.usdBalance)
        assertDecimal("0.01000000", filled.wallet.btcBalance)
        assertDecimal("600.0025", filled.trade.totalUsd)
        assertEquals(price, filled.trade.executionPrice)
        assertEquals(1000L, filled.trade.executedAtMillis)
        assertDecimal("10000.00", filled.wallet.portfolioValue(price)!!)
        assertDecimal("10000.00", initial.usdBalance)
    }

    @Test
    fun sellUsesCapturedPriceAndRealizesPriceChange() {
        val purchased = TradingEngine.execute(initial, TradeSide.BUY, "0.1", BigDecimal("60000"), 1000) as TradeResult.Filled
        val sold = TradingEngine.execute(purchased.wallet, TradeSide.SELL, "0.1", BigDecimal("65000"), 2000) as TradeResult.Filled
        assertDecimal("10500", sold.wallet.usdBalance)
        assertDecimal("0", sold.wallet.btcBalance)
        assertDecimal("6500", sold.trade.totalUsd)
        assertEquals(TradeSide.SELL, sold.trade.side)
    }

    @Test
    fun entireCashBalanceCanBeSpentExactly() {
        val result = TradingEngine.execute(initial, TradeSide.BUY, "0.2", BigDecimal("50000"), 1000) as TradeResult.Filled
        assertDecimal("0", result.wallet.usdBalance)
    }

    @Test
    fun insufficientCashIsRejected() {
        assertEquals(TradeResult.Rejected(TradeRejection.INSUFFICIENT_USD),
            TradingEngine.execute(initial, TradeSide.BUY, "1", price, 1000))
    }

    @Test
    fun sellingMoreThanHoldingsIsRejected() {
        assertEquals(TradeResult.Rejected(TradeRejection.INSUFFICIENT_BTC),
            TradingEngine.execute(initial, TradeSide.SELL, "0.00000001", price, 1000))
    }

    @Test
    fun invalidQuantitiesAreRejectedWithoutRounding() {
        for (input in listOf("", "0", "-1", "1e-8", "NaN", "1,000", "0.000000001", "1.000000000", "1234567890123", ".", "+1")) {
            assertNull(input, TradingEngine.parseQuantity(input))
            assertEquals(input, TradeResult.Rejected(TradeRejection.INVALID_QUANTITY),
                TradingEngine.execute(initial, TradeSide.BUY, input, price, 1000))
        }
    }

    @Test
    fun nonPositivePriceIsRejected() {
        for (invalid in listOf(BigDecimal.ZERO, BigDecimal("-1"))) {
            assertEquals(TradeResult.Rejected(TradeRejection.INVALID_PRICE),
                TradingEngine.execute(initial, TradeSide.BUY, "0.01", invalid, 1000))
        }
    }

    @Test
    fun oneSatoshiRoundTripDoesNotLoseFractionalCents() {
        val buy = TradingEngine.execute(initial, TradeSide.BUY, "0.00000001", price, 1000) as TradeResult.Filled
        assertDecimal("0.0006000025", buy.trade.totalUsd)
        val sell = TradingEngine.execute(buy.wallet, TradeSide.SELL, "0.00000001", price, 2000) as TradeResult.Filled
        assertDecimal("10000.00", sell.wallet.usdBalance)
        assertDecimal("0", sell.wallet.btcBalance)
    }

    @Test
    fun decimalInputAllowsCommonForms() {
        assertEquals(BigDecimal("0.10000000"), TradingEngine.parseQuantity(" .1 "))
        assertEquals(BigDecimal("1.00000000"), TradingEngine.parseQuantity("1."))
    }

    private fun assertDecimal(expected: String, actual: BigDecimal) {
        assertEquals(0, BigDecimal(expected).compareTo(actual))
    }
}
