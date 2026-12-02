package com.next.papertrade.domain

import com.next.papertrade.domain.model.Trade
import com.next.papertrade.domain.model.TradeRejection
import com.next.papertrade.domain.model.TradeResult
import com.next.papertrade.domain.model.TradeSide
import com.next.papertrade.domain.model.Wallet
import java.math.BigDecimal
import java.math.RoundingMode

/** Pure, deterministic market-order calculation: no network, database or Android dependencies. */
object TradingEngine {
    // BTC is divisible into 100 million satoshis. Bound input size and reject scientific notation.
    private val quantityPattern = Regex("(?:[0-9]{1,12}(?:\\.[0-9]{0,8})?|\\.[0-9]{1,8})")

    fun parseQuantity(text: String): BigDecimal? {
        val value = text.trim()
        if (value.length > 21 || !quantityPattern.matches(value)) return null
        return value.toBigDecimalOrNull()?.takeIf { it.signum() > 0 }?.setScale(8)
    }

    /** Accept the locale's decimal key, never group separators or mixed formats. */
    fun normalizeQuantityInput(text: String, decimalSeparator: Char): String =
        if (decimalSeparator != '.' && '.' !in text && text.count { it == decimalSeparator } == 1) {
            text.replace(decimalSeparator, '.')
        } else text

    private val maxInputQuantity = BigDecimal("999999999999.99999999")

    /** Round down to whole satoshis so a max-buy suggestion never overspends at this quote. */
    fun maxBuyQuantity(wallet: Wallet, price: BigDecimal): BigDecimal? {
        if (price.signum() <= 0) return null
        return wallet.usdBalance.divide(price, 8, RoundingMode.DOWN).min(maxInputQuantity)
            .takeIf { it.signum() > 0 }
    }

    fun maxSellQuantity(wallet: Wallet): BigDecimal? =
        wallet.btcBalance.setScale(8, RoundingMode.DOWN).min(maxInputQuantity).takeIf { it.signum() > 0 }

    fun execute(
        wallet: Wallet,
        side: TradeSide,
        quantityText: String,
        price: BigDecimal,
        executedAtMillis: Long
    ): TradeResult {
        val quantity = parseQuantity(quantityText)
            ?: return TradeResult.Rejected(TradeRejection.INVALID_QUANTITY)
        if (price.signum() <= 0) return TradeResult.Rejected(TradeRejection.INVALID_PRICE)

        // Preserve the exact notional, including fractional cents. Only the UI rounds for display.
        // No fees or slippage: this assessment is a simulated market order at the captured price.
        val total = quantity.multiply(price)
        val updated = when (side) {
            TradeSide.BUY -> {
                if (total > wallet.usdBalance) {
                    return TradeResult.Rejected(TradeRejection.INSUFFICIENT_USD)
                }
                Wallet(wallet.usdBalance.subtract(total), wallet.btcBalance.add(quantity))
            }
            TradeSide.SELL -> {
                if (quantity > wallet.btcBalance) {
                    return TradeResult.Rejected(TradeRejection.INSUFFICIENT_BTC)
                }
                Wallet(wallet.usdBalance.add(total), wallet.btcBalance.subtract(quantity))
            }
        }
        return TradeResult.Filled(
            wallet = updated,
            trade = Trade(
                side = side,
                quantityBtc = quantity,
                executionPrice = price,
                totalUsd = total,
                executedAtMillis = executedAtMillis
            )
        )
    }
}
