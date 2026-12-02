package com.next.papertrade.domain

import com.next.papertrade.domain.model.*
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import kotlin.random.Random

class TradingHardeningTest {
    private val initial = Wallet(BigDecimal("10000.00"), BigDecimal.ZERO)
    private val satoshi = BigDecimal("0.00000001")

    @Test fun maxBuyFloorsToWholeSatoshis() {
        val price = BigDecimal("60123.45678901")
        val max = checkNotNull(TradingEngine.maxBuyQuantity(initial, price))
        assertEquals(8, max.scale())
        assertTrue(max.multiply(price) <= initial.usdBalance)
        assertTrue(max.add(satoshi).multiply(price) > initial.usdBalance)
        val filled = TradingEngine.execute(initial, TradeSide.BUY, max.toPlainString(), price, 1) as TradeResult.Filled
        assertTrue(filled.wallet.usdBalance < satoshi.multiply(price))
        assertNull(TradingEngine.maxBuyQuantity(Wallet(BigDecimal("0.00000001"), BigDecimal.ZERO), price))
        assertNull(TradingEngine.maxBuyQuantity(initial, BigDecimal.ZERO))
    }

    @Test fun maxSellAllowsFullHoldingsAndDisablesEmptyWallet() {
        val wallet = Wallet(BigDecimal("5"), BigDecimal("0.01234567"))
        val max = checkNotNull(TradingEngine.maxSellQuantity(wallet))
        val filled = TradingEngine.execute(wallet, TradeSide.SELL, max.toPlainString(), BigDecimal("60000"), 1) as TradeResult.Filled
        assertEquals(0, filled.wallet.btcBalance.signum())
        assertNull(TradingEngine.maxSellQuantity(initial))
    }

    @Test fun decimalCommaIsAcceptedOnlyForTheLocaleAndGroupingIsNotSupported() {
        assertEquals("0.0123", TradingEngine.normalizeQuantityInput("0,0123", ','))
        assertEquals(BigDecimal("0.01230000"), TradingEngine.parseQuantity(TradingEngine.normalizeQuantityInput("0,0123", ',')))
        for (input in listOf("1,000.25", "1,2,3", "1 000,25")) {
            assertNull(TradingEngine.parseQuantity(TradingEngine.normalizeQuantityInput(input, ',')))
        }
        assertNull(TradingEngine.parseQuantity(TradingEngine.normalizeQuantityInput("1,000", '.')))
        assertEquals("0.1", TradingEngine.normalizeQuantityInput("0.1", ','))
    }

    @Test fun volatilePriceInvalidatesPreviouslyAffordableOrder() {
        val quantity = "0.15"
        assertTrue(TradingEngine.execute(initial, TradeSide.BUY, quantity, BigDecimal("60000"), 1) is TradeResult.Filled)
        assertEquals(TradeResult.Rejected(TradeRejection.INSUFFICIENT_USD),
            TradingEngine.execute(initial, TradeSide.BUY, quantity, BigDecimal("100000"), 2))
        assertEquals(BigDecimal("10000.00"), initial.usdBalance)
        assertEquals(BigDecimal.ZERO, initial.btcBalance)
    }

    @Test fun thousandsOfOrdersPreserveWalletAndLedgerInvariantsDuringVolatility() {
        val random = Random(20261201)
        var wallet = initial
        var ledgerCash = initial.usdBalance
        var ledgerBtc = initial.btcBalance
        var fills = 0
        repeat(5_000) { i ->
            // Wide price range, eight decimal digits, mixed sides and deliberately unaffordable orders.
            val price = BigDecimal.valueOf(random.nextLong(1_000_000_000L, 25_000_000_000_000L), 8)
            val side = if (random.nextBoolean()) TradeSide.BUY else TradeSide.SELL
            val quantity = BigDecimal.valueOf(random.nextLong(1L, 25_000_001L), 8)
            val before = wallet
            val result = TradingEngine.execute(wallet, side, quantity.toPlainString(), price, i.toLong())
            when (result) {
                is TradeResult.Filled -> {
                    fills++
                    assertEquals(price, result.trade.executionPrice)
                    assertEquals(0, quantity.multiply(price).compareTo(result.trade.totalUsd))
                    val sign = if (side == TradeSide.BUY) BigDecimal.ONE else BigDecimal.ONE.negate()
                    ledgerCash = ledgerCash.subtract(result.trade.totalUsd.multiply(sign))
                    ledgerBtc = ledgerBtc.add(quantity.multiply(sign))
                    wallet = result.wallet
                    assertEquals(0, before.portfolioValue(price)!!.compareTo(wallet.portfolioValue(price)))
                }
                is TradeResult.Rejected -> {
                    assertEquals(if (side == TradeSide.BUY) TradeRejection.INSUFFICIENT_USD else TradeRejection.INSUFFICIENT_BTC, result.reason)
                    assertEquals(before, wallet)
                }
            }
            assertTrue(wallet.usdBalance.signum() >= 0)
            assertTrue(wallet.btcBalance.signum() >= 0)
            assertEquals(0, ledgerCash.compareTo(wallet.usdBalance))
            assertEquals(0, ledgerBtc.compareTo(wallet.btcBalance))
        }
        assertTrue(fills > 100)
    }
}
