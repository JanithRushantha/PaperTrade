package com.next.papertrade.ui.trading

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.annotation.MainThread
import androidx.lifecycle.viewModelScope
import com.next.papertrade.data.repository.MarketRepository
import com.next.papertrade.data.repository.WalletRepository
import com.next.papertrade.data.repository.TradingRepository
import com.next.papertrade.domain.TradingEngine
import com.next.papertrade.domain.model.TradeRejection
import com.next.papertrade.domain.model.TradeResult
import com.next.papertrade.domain.model.TradeSide
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class MarketViewModel(
    private val repository: MarketRepository,
    private val walletRepository: WalletRepository,
    private val tradingRepository: TradingRepository
) : ViewModel() {
    private val _state = MutableStateFlow(MarketUiState())
    val state: StateFlow<MarketUiState> = _state.asStateFlow()
    private var session: Job? = null
    private var walletJob: Job? = null
    private var ledgerJob: Job? = null

    init {
        retryWallet()
        retryLedger()
    }

    /** Local state is independent of whether the network session is running. */
    fun retryWallet() {
        if (walletJob?.isActive == true) return
        _state.update { it.copy(wallet = WalletUiState.Loading) }
        walletJob = viewModelScope.launch {
            try {
                walletRepository.observeWallet().collect { wallet ->
                    _state.update { it.copy(wallet = WalletUiState.Ready(wallet)) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Unable to load wallet", e)
                _state.update { it.copy(wallet = WalletUiState.Error) }
            }
        }
    }

    fun retryLedger() {
        if (ledgerJob?.isActive == true) return
        _state.update { it.copy(ledger = LedgerUiState.Loading) }
        ledgerJob = viewModelScope.launch {
            try {
                tradingRepository.observeTrades().collect { trades ->
                    _state.update { it.copy(ledger = LedgerUiState.Ready(trades)) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Unable to load trade history", e)
                _state.update { it.copy(ledger = LedgerUiState.Error) }
            }
        }
    }

    @MainThread
    fun changeQuantity(value: String) {
        if (_state.value.submittingOrder || value.length > 32) return
        _state.update { it.copy(quantity = value, orderFeedback = null) }
    }

    @MainThread
    fun submitOrder(side: TradeSide) {
        val snapshot = _state.value
        if (snapshot.submittingOrder || snapshot.quantity.isBlank()) return
        if (snapshot.wallet !is WalletUiState.Ready) {
            showOrderError("Your wallet is not ready.")
            return
        }
        // Capture once, synchronously at the user action. Do not read a later tick in the database.
        val price = snapshot.livePriceAt(SystemClock.elapsedRealtime())
        if (price == null) {
            showOrderError("A fresh live price is required to trade.")
            return
        }
        if (TradingEngine.parseQuantity(snapshot.quantity) == null) {
            showOrderError("Enter a positive BTC quantity (up to 8 decimal places).")
            return
        }
        val executedAt = System.currentTimeMillis()
        // Set before launching so repeated taps cannot start overlapping orders from this UI.
        _state.update { it.copy(submittingOrder = true, orderFeedback = null) }
        viewModelScope.launch {
            try {
                when (val result = tradingRepository.execute(side, snapshot.quantity, price, executedAt)) {
                    is TradeResult.Filled -> _state.update {
                        it.copy(quantity = "", orderFeedback = OrderFeedback(
                            "${if (side == TradeSide.BUY) "Buy" else "Sell"} order filled at ${result.trade.executionPrice.stripTrailingZeros().toPlainString()} USD/BTC.",
                            isError = false
                        ))
                    }
                    is TradeResult.Rejected -> showOrderError(when (result.reason) {
                        TradeRejection.INVALID_QUANTITY -> "Enter a positive BTC quantity (up to 8 decimal places)."
                        TradeRejection.INVALID_PRICE -> "The market price is invalid."
                        TradeRejection.INSUFFICIENT_USD -> "Insufficient USD balance."
                        TradeRejection.INSUFFICIENT_BTC -> "Insufficient BTC balance."
                    })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Unable to execute local order", e)
                showOrderError("Couldn't complete the order. Check your wallet and history before retrying.")
            } finally {
                _state.update { it.copy(submittingOrder = false) }
            }
        }
    }

    private fun showOrderError(message: String) {
        _state.update { it.copy(orderFeedback = OrderFeedback(message, isError = true)) }
    }

    /** Called when the Activity is visible. At most one session is active. */
    fun start() {
        if (session?.isActive == true) return
        _state.update { it.copy(connection = ConnectionState.CONNECTING, lastTickReceivedAt = null) }
        session = viewModelScope.launch {
            launch { loadHistory() }
            launch { streamPrices() }
            launch { monitorFreshness() }
        }
    }

    fun stop() {
        session?.cancel()
        session = null
        _state.update { it.copy(connection = ConnectionState.PAUSED, loadingHistory = false) }
    }

    fun retry() {
        stop()
        start()
    }

    private suspend fun loadHistory() {
        _state.update { it.copy(loadingHistory = true, historyError = null) }
        try {
            val candles = repository.loadCandles()
            _state.update { it.copy(candles = candles, loadingHistory = false) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Unable to load market history", e)
            _state.update { it.copy(loadingHistory = false, historyError = "Couldn't load market history. Try again.") }
        }
    }

    private suspend fun streamPrices() {
        var retryDelay = 1_000L
        while (true) {
            try {
                repository.observeTrades().collect { tick ->
                    retryDelay = 1_000L
                    _state.update {
                        it.copy(
                            latestTick = tick,
                            lastTickReceivedAt = SystemClock.elapsedRealtime(),
                            connection = ConnectionState.LIVE
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Market stream disconnected", e)
            }
            _state.update { it.copy(connection = ConnectionState.RECONNECTING) }
            delay(retryDelay)
            retryDelay = (retryDelay * 2).coerceAtMost(30_000L)
        }
    }

    private suspend fun monitorFreshness() {
        while (true) {
            delay(1_000)
            val now = SystemClock.elapsedRealtime()
            _state.update { current ->
                val receivedAt = current.lastTickReceivedAt
                if (current.connection == ConnectionState.LIVE && receivedAt != null && now - receivedAt > MAX_TICK_AGE_MILLIS) {
                    current.copy(connection = ConnectionState.STALE)
                } else current
            }
        }
    }

    private companion object {
        const val TAG = "PaperTradeMarket"
    }
}
