package com.next.papertrade.domain.model

import java.math.BigDecimal

enum class TradeSide { BUY, SELL }

data class Trade(
    val id: Long = 0,
    val side: TradeSide,
    val quantityBtc: BigDecimal,
    val executionPrice: BigDecimal,
    val totalUsd: BigDecimal,
    val executedAtMillis: Long
)

enum class TradeRejection {
    INVALID_QUANTITY, INVALID_PRICE, INSUFFICIENT_USD, INSUFFICIENT_BTC
}

sealed interface TradeResult {
    data class Filled(val wallet: Wallet, val trade: Trade) : TradeResult
    data class Rejected(val reason: TradeRejection) : TradeResult
}
