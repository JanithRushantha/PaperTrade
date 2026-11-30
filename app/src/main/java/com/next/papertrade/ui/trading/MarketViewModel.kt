package com.next.papertrade.ui.trading

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.annotation.MainThread
import androidx.lifecycle.viewModelScope
import com.next.papertrade.data.repository.MarketRepository
import com.next.papertrade.data.repository.MarketPriceRepository
import com.next.papertrade.domain.MarketFreshness
import com.next.papertrade.domain.model.MarketTick
import kotlinx.coroutines.channels.Channel
import com.next.papertrade.data.repository.WalletRepository
import com.next.papertrade.data.repository.TradingRepository
import com.next.papertrade.domain.CandleSeries
import com.next.papertrade.domain.TradingEngine
import com.next.papertrade.domain.model.TradeRejection
import com.next.papertrade.domain.model.TradeResult
import com.next.papertrade.domain.model.TradeSide
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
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
    private val tradingRepository: TradingRepository,
    private val marketPriceRepository: MarketPriceRepository
) : ViewModel() {
    private val _state = MutableStateFlow(MarketUiState())
    val state: StateFlow<MarketUiState> = _state.asStateFlow()
    private var session: Job? = null
    private var walletJob: Job? = null
    private var ledgerJob: Job? = null
    private val cacheWrites = Channel<MarketTick>(Channel.CONFLATED)

    init {
        retryWallet()
        retryLedger()
        viewModelScope.launch {
            try {
                val cached = marketPriceRepository.lastKnown()
                _state.update { it.copy(cachedTick = cached) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Unable to read cached quote", e)
            }
        }
        viewModelScope.launch {
            // First accepted tick is stored promptly. During bursts, coalesce pending ticks
            // rather than writing to SQLite on every WebSocket message.
            for (tick in cacheWrites) {
                try {
                    marketPriceRepository.save(tick)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Unable to cache market quote", e)
                }
                delay(CACHE_WRITE_INTERVAL_MILLIS)
            }
        }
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
        val tick = snapshot.liveTickAt(SystemClock.elapsedRealtime())
        if (tick == null) {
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
                when (val result = tradingRepository.execute(side, snapshot.quantity, tick, executedAt)) {
                    is TradeResult.Filled -> _state.update {
                        it.copy(quantity = "", orderFeedback = OrderFeedback(
                            "${if (side == TradeSide.BUY) "Bought" else "Sold"} ${btcText(result.trade.quantityBtc)} at ${executionPriceText(result.trade.executionPrice)}.",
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
        _state.update { it.copy(
            connection = ConnectionState.CONNECTING, lastTickReceivedAt = null,
            chartConnection = ConnectionState.CONNECTING, lastCandleReceivedAt = null
        ) }
        session = viewModelScope.launch {
            launch { streamCandles() }
            launch { streamPrices() }
            launch { monitorFreshness() }
        }
    }

    fun stop() {
        session?.cancel()
        session = null
        _state.update { it.copy(
            connection = ConnectionState.PAUSED, chartConnection = ConnectionState.PAUSED,
            loadingHistory = false, lastTickReceivedAt = null, lastCandleReceivedAt = null
        ) }
    }

    fun retry() {
        stop()
        start()
    }

    private suspend fun loadHistory(series: CandleSeries) {
        _state.update { it.copy(loadingHistory = true, historyError = null) }
        try {
            val candles = repository.loadCandles()
            series.replaceHistory(candles)
            _state.update { it.copy(candles = series.candles, loadingHistory = false) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Unable to load market history", e)
            _state.update { it.copy(loadingHistory = false, historyError = "Couldn't load market history. Try again.") }
        }
    }

    /** A separate chart stream cannot interrupt the trade-price stream or order execution. */
    private suspend fun streamCandles() {
        val series = CandleSeries(_state.value.candles)
        var retryDelay = 1_000L
        while (true) {
            series.beginAttempt()
            _state.update { it.copy(lastCandleReceivedAt = null) }
            coroutineScope {
                // Keep REST independent: even if the socket fails immediately,
                // allow the historical request to finish and display its data.
                launch { loadHistory(series) }
                var lastAcceptedAt = SystemClock.elapsedRealtime()
                val stream = launch {
                    try {
                        repository.observeCandles().collect { update ->
                            if (MarketFreshness.eventAge(update.eventTimeMillis, System.currentTimeMillis()) != null && series.apply(update)) {
                                retryDelay = 1_000L
                                lastAcceptedAt = SystemClock.elapsedRealtime()
                                _state.update { it.copy(
                                    candles = series.candles,
                                    lastCandleReceivedAt = lastAcceptedAt,
                                    chartConnection = ConnectionState.LIVE
                                ) }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Candle stream disconnected", e)
                    }
                }
                val watchdog = launch {
                    while (true) {
                        delay(1_000L)
                        if (SystemClock.elapsedRealtime() - lastAcceptedAt > CHART_TIMEOUT_MILLIS) {
                            // A socket can still respond to pings while delivering no data.
                            stream.cancel()
                            return@launch
                        }
                    }
                }
                try {
                    stream.join()
                } finally {
                    watchdog.cancel()
                }
                _state.update { it.copy(chartConnection = ConnectionState.RECONNECTING) }
            }
            delay(retryDelay)
            retryDelay = (retryDelay * 2).coerceAtMost(30_000L)
        }
    }

    private suspend fun streamPrices() {
        var retryDelay = 1_000L
        while (true) {
            coroutineScope {
                var lastAcceptedAt = SystemClock.elapsedRealtime()
                val stream = launch {
                    try {
                        repository.observeTrades().collect { tick ->
                            val age = MarketFreshness.exchangeAge(tick, _state.value.latestTick, System.currentTimeMillis())
                                ?: return@collect
                            retryDelay = 1_000L
                            lastAcceptedAt = SystemClock.elapsedRealtime()
                            _state.update {
                                it.copy(latestTick = tick, lastTickReceivedAt = lastAcceptedAt,
                                    lastTickExchangeAgeMillis = age, connection = ConnectionState.LIVE)
                            }
                            cacheWrites.trySend(tick)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Market stream disconnected", e)
                    }
                }
                val watchdog = launch {
                    while (true) {
                        delay(1_000L)
                        if (SystemClock.elapsedRealtime() - lastAcceptedAt > TRADE_TIMEOUT_MILLIS) {
                            // A connection can be open and answering pings but deliver no fresh quotes.
                            stream.cancel()
                            return@launch
                        }
                    }
                }
                try {
                    stream.join()
                } finally {
                    watchdog.cancel()
                }
                _state.update { it.copy(connection = ConnectionState.RECONNECTING, lastTickReceivedAt = null) }
            }
            delay(retryDelay)
            retryDelay = (retryDelay * 2).coerceAtMost(30_000L)
        }
    }

    private suspend fun monitorFreshness() {
        while (true) {
            delay(1_000)
            val now = SystemClock.elapsedRealtime()
            _state.update { current ->
                val candleReceivedAt = current.lastCandleReceivedAt
                val priceStale = current.connection == ConnectionState.LIVE && current.liveTickAt(now) == null
                val chartStale = current.chartConnection == ConnectionState.LIVE && candleReceivedAt != null &&
                    now - candleReceivedAt > MAX_TICK_AGE_MILLIS
                if (priceStale || chartStale) current.copy(
                    connection = if (priceStale) ConnectionState.STALE else current.connection,
                    chartConnection = if (chartStale) ConnectionState.STALE else current.chartConnection
                ) else current
            }
        }
    }

    private companion object {
        const val TAG = "PaperTradeMarket"
        const val CHART_TIMEOUT_MILLIS = 15_000L
        const val TRADE_TIMEOUT_MILLIS = 15_000L
        const val CACHE_WRITE_INTERVAL_MILLIS = 2_000L
    }
}
