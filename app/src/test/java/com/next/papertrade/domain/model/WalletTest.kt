package com.next.papertrade.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class WalletTest {
    @Test
    fun cashOnlyPortfolioDoesNotRequireMarketData() {
        val wallet = Wallet(BigDecimal("10000.00"), BigDecimal.ZERO)
        assertEquals(BigDecimal("10000.00"), wallet.portfolioValue(null))
    }

    @Test
    fun portfolioValueUsesExactDecimalArithmetic() {
        val wallet = Wallet(BigDecimal("9000.00"), BigDecimal("0.01000000"))
        val value = wallet.portfolioValue(BigDecimal("65000.25"))
        assertEquals(0, BigDecimal("9650.0025").compareTo(value!!))
    }

    @Test
    fun missingPriceIsNotSilentlyTreatedAsZero() {
        val wallet = Wallet(BigDecimal("9000.00"), BigDecimal("0.01"))
        assertNull(wallet.portfolioValue(null))
        assertNull(wallet.portfolioValue(BigDecimal.ZERO))
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeCashBalanceIsRejected() {
        Wallet(BigDecimal("-0.01"), BigDecimal.ZERO)
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeBitcoinBalanceIsRejected() {
        Wallet(BigDecimal.ZERO, BigDecimal("-0.00000001"))
    }
}
