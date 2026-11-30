package com.next.papertrade.domain.model

import java.math.BigDecimal

/** Simulated holdings, independent of Android and the database. */
data class Wallet(
    val usdBalance: BigDecimal,
    val btcBalance: BigDecimal
) {
    init {
        require(usdBalance.signum() >= 0) { "USD balance cannot be negative" }
        require(btcBalance.signum() >= 0) { "BTC balance cannot be negative" }
    }

    /** Null when a BTC valuation is needed but no market price is available. */
    fun portfolioValue(price: BigDecimal?): BigDecimal? {
        if (btcBalance.signum() == 0) return usdBalance
        if (price == null || price.signum() <= 0) return null
        return usdBalance.add(btcBalance.multiply(price))
    }
}
