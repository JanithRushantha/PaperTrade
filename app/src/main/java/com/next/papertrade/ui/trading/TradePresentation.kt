package com.next.papertrade.ui.trading

import com.next.papertrade.domain.model.Trade
import com.next.papertrade.domain.model.TradeSide
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun usd(value: BigDecimal): String = NumberFormat.getCurrencyInstance(Locale.US).format(value)

/** The execution price is displayed without losing any exchange decimal digits. */
internal fun executionPriceText(price: BigDecimal): String {
    val digits = price.stripTrailingZeros().scale().coerceAtLeast(2)
    return NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = digits
        roundingMode = RoundingMode.UNNECESSARY
    }.format(price).let { "\$$it / BTC" }
}

internal fun tradeUsd(value: BigDecimal): String =
    if (value.signum() > 0 && value < BigDecimal("0.01")) "Less than $0.01" else usd(value)

internal fun signedUsd(value: BigDecimal): String = if (value.signum() > 0) "+${usd(value)}" else usd(value)

internal fun signedPercent(value: BigDecimal): String {
    val formatted = NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }.format(value)
    return "${if (value.signum() > 0) "+" else ""}$formatted%"
}

internal fun btcText(value: BigDecimal): String = "${value.toPlainString()} BTC"

internal fun tradeDate(millis: Long): String = DateTimeFormatter.ofPattern("MMM d, yyyy · HH:mm:ss", Locale.US)
    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(millis))

internal enum class TradeFilter(val label: String) {
    ALL("All"), BUY("Buys"), SELL("Sells");

    fun apply(trades: List<Trade>): List<Trade> = when (this) {
        ALL -> trades
        BUY -> trades.filter { it.side == TradeSide.BUY }
        SELL -> trades.filter { it.side == TradeSide.SELL }
    }
}
