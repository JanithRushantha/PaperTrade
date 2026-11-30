package com.next.papertrade.domain.model

import java.math.BigDecimal

/** One Binance kline, identified by its UTC opening timestamp. */
data class Candle(
    val openTimeMillis: Long,
    val open: BigDecimal,
    val high: BigDecimal,
    val low: BigDecimal,
    val close: BigDecimal,
    val closeTimeMillis: Long
) {
    init {
        require(openTimeMillis >= 0 && closeTimeMillis >= openTimeMillis)
        require(low.signum() > 0 && high >= low)
        require(open in low..high && close in low..high)
    }
}

/** The price of an actual BTCUSDT trade, received over the public stream. */
data class MarketTick(
    val price: BigDecimal,
    val tradeTimeMillis: Long,
    val tradeId: Long
) {
    init {
        require(price.signum() > 0)
        require(tradeTimeMillis >= 0 && tradeId >= 0)
    }
}

/** A full exchange-provided kline snapshot, not a synthetic trade aggregation. */
internal data class CandleUpdate(
    val candle: Candle,
    val eventTimeMillis: Long,
    val isClosed: Boolean
) {
    init { require(eventTimeMillis >= 0) }
}
