package com.next.papertrade.ui.trading

import com.next.papertrade.domain.model.Wallet
import java.math.BigDecimal
import java.math.RoundingMode

/** Presentation-only breakdown; the Wallet remains the source of portfolio valuation. */
internal data class PortfolioMetrics(
    val total: BigDecimal?,
    val btcValue: BigDecimal?,
    val netChange: BigDecimal?,
    val netChangePercent: BigDecimal?,
    val btcFraction: Float?
) {
    companion object {
        // There are no deposits or withdrawals in the simulator.
        private val startingCapital = BigDecimal("10000.00")
        private val hundred = BigDecimal("100")

        fun from(wallet: Wallet, price: BigDecimal?): PortfolioMetrics {
            val total = wallet.portfolioValue(price)
            val btcValue = total?.subtract(wallet.usdBalance)
            val netChange = total?.subtract(startingCapital)
            return PortfolioMetrics(
                total = total,
                btcValue = btcValue,
                netChange = netChange,
                netChangePercent = netChange?.multiply(hundred)?.divide(startingCapital, 4, RoundingMode.HALF_UP),
                btcFraction = if (total != null && total.signum() > 0 && btcValue != null) {
                    btcValue.divide(total, 8, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
                } else null
            )
        }
    }
}
