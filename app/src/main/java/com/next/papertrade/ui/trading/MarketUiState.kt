package com.next.papertrade.ui.trading

import com.next.papertrade.domain.MarketFreshness
import com.next.papertrade.domain.model.Candle
import com.next.papertrade.domain.model.MarketTick
import com.next.papertrade.domain.model.Trade
import com.next.papertrade.domain.model.Wallet
import java.math.BigDecimal

internal const val MAX_TICK_AGE_MILLIS = MarketFreshness.MAX_AGE_MILLIS

internal enum class ConnectionState { CONNECTING, LIVE, STALE, RECONNECTING, PAUSED }

internal sealed interface WalletUiState {
    data object Loading : WalletUiState
    data class Ready(val wallet: Wallet) : WalletUiState
    data object Error : WalletUiState
}

internal sealed interface LedgerUiState {
    data object Loading : LedgerUiState
    data class Ready(val trades: List<Trade>) : LedgerUiState
    data object Error : LedgerUiState
}

internal data class OrderFeedback(val message: String, val isError: Boolean)

internal data class MarketUiState(
    val candles: List<Candle> = emptyList(),
    val loadingHistory: Boolean = false,
    val historyError: String? = null,
    val chartConnection: ConnectionState = ConnectionState.PAUSED,
    val lastCandleReceivedAt: Long? = null,
    val latestTick: MarketTick? = null,
    val cachedTick: MarketTick? = null,
    val lastTickExchangeAgeMillis: Long = 0L,
    val lastTickReceivedAt: Long? = null,
    val connection: ConnectionState = ConnectionState.PAUSED,
    val wallet: WalletUiState = WalletUiState.Loading,
    val ledger: LedgerUiState = LedgerUiState.Loading,
    val quantity: String = "",
    val submittingOrder: Boolean = false,
    val orderFeedback: OrderFeedback? = null,
    val rateLimitSeconds: Long = 0L,
    val refreshCoolingDown: Boolean = false,
    val timestampIssue: Boolean = false
) {
    /** One quote snapshot for all valuation UI. Cached data is display-only. */
    val valuationTick: MarketTick? get() = latestTick ?: cachedTick

    /** Never fall back to a REST candle or a disconnected/stale tick for execution. */
    fun liveTickAt(nowElapsedMillis: Long): MarketTick? {
        if (connection != ConnectionState.LIVE) return null
        val receivedAt = lastTickReceivedAt ?: return null
        if (!MarketFreshness.isFresh(receivedAt, nowElapsedMillis, lastTickExchangeAgeMillis)) return null
        return latestTick
    }

    fun livePriceAt(nowElapsedMillis: Long): BigDecimal? = liveTickAt(nowElapsedMillis)?.price
}
