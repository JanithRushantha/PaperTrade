package com.next.papertrade.ui.trading

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.annotation.MainThread
import androidx.lifecycle.viewModelScope
import com.next.papertrade.data.repository.MarketRepository
import com.next.papertrade.data.remote.MarketRetryPolicy
import com.next.papertrade.data.remote.MarketHttpException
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
import java.text.DecimalFormatSymbols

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
    private var lastManualRefreshAt: Long? = null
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
        val normalized = TradingEngine.normalizeQuantityInput(value, DecimalFormatSymbols.getInstance().decimalSeparator)
        _state.update { it.copy(quantity = normalized, orderFeedback = null) }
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
                            "Order #${result.trade.id} filled: ${if (side == TradeSide.BUY) "bought" else "sold"} ${btcText(result.trade.quantityBtc)} at ${executionPriceText(result.trade.executionPrice)}.",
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

    @MainThread
    fun retry() {
        val now = SystemClock.elapsedRealtime()
        // A UI refresh must not cancel/restart sockets repeatedly or bypass server backoff.
        if (repository.rateLimitRemainingMillis() > 0 || manualRefreshRemaining(now) > 0) return
        lastManualRefreshAt = now
        _state.update { it.copy(refreshCoolingDown = true) }
        stop()
        start()
    }

    private fun manualRefreshRemaining(now: Long): Long = lastManualRefreshAt?.let {
        (MarketRetryPolicy.MANUAL_COOLDOWN - (now - it)).coerceAtLeast(0L)
    } ?: 0L

    private suspend fun loadHistory(series: CandleSeries): Boolean {
        _state.update { it.copy(loadingHistory = true) }
        try {
            val candles = repository.loadCandles()
            series.replaceHistory(candles)
            _state.update { it.copy(candles = series.candles, loadingHistory = false, historyError = null) }
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Unable to load market history", e)
            val message = if (e is MarketHttpException && e.limited) {
                "Exchange rate limit. History will retry after the required wait."
            } else "Couldn't load market history. Retrying automatically."
            _state.update { it.copy(loadingHistory = false, historyError = message) }
            return false
        }
    }

    /** A separate chart stream cannot interrupt the trade-price stream or order execution. */
    private suspend fun streamCandles(): Unit = coroutineScope {
        val series = CandleSeries(_state.value.candles)
        // A single REST worker survives individual kline reconnects. Conflated requests
        // avoid parallel backfills; failed history can recover with a healthy socket.
        val historyRequests = Channel<Unit>(Channel.CONFLATED)
        launch {
            for (request in historyRequests) {
                MarketRetryPolicy.retryHistory(load = { loadHistory(series) })
            }
        }
        var retryDelay = MarketRetryPolicy.INITIAL_DELAY
        while (true) {
            historyRequests.trySend(Unit)
            // Preserve accepted live candle metadata while a delayed REST response is pending.
            // The entire series is recreated when the visible Activity session restarts.
            _state.update { it.copy(lastCandleReceivedAt = null) }
            repository.awaitMarketAccess()
            coroutineScope {
                val attemptStartedAt = SystemClock.elapsedRealtime()
                var lastAcceptedAt = attemptStartedAt
                val stream = launch {
                    try {
                        repository.observeCandles().collect { update ->
                            if (MarketFreshness.eventAge(update.eventTimeMillis, System.currentTimeMillis()) != null && series.apply(update)) {
                                lastAcceptedAt = SystemClock.elapsedRealtime()
                                if (lastAcceptedAt - attemptStartedAt >= STABLE_CONNECTION_MILLIS) {
                                    retryDelay = MarketRetryPolicy.INITIAL_DELAY
                                }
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
            delay(MarketRetryPolicy.jitteredDelay(retryDelay))
            retryDelay = MarketRetryPolicy.nextDelay(retryDelay)
        }
    }

    private suspend fun streamPrices() {
        var retryDelay = MarketRetryPolicy.INITIAL_DELAY
        while (true) {
            repository.awaitMarketAccess()
            coroutineScope {
                val attemptStartedAt = SystemClock.elapsedRealtime()
                var lastAcceptedAt = attemptStartedAt
                val stream = launch {
                    try {
                        repository.observeTrades().collect { tick ->
                            val wallNow = System.currentTimeMillis()
                            if (MarketFreshness.eventAge(tick.tradeTimeMillis, wallNow) == null) {
                                _state.update { it.copy(timestampIssue = true) }
                                return@collect
                            }
                            val age = MarketFreshness.exchangeAge(tick, _state.value.latestTick, wallNow)
                                ?: return@collect
                            lastAcceptedAt = SystemClock.elapsedRealtime()
                            if (lastAcceptedAt - attemptStartedAt >= STABLE_CONNECTION_MILLIS) {
                                retryDelay = MarketRetryPolicy.INITIAL_DELAY
                            }
                            _state.update {
                                it.copy(latestTick = tick, lastTickReceivedAt = lastAcceptedAt,
                                    lastTickExchangeAgeMillis = age, connection = ConnectionState.LIVE, timestampIssue = false)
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
            delay(MarketRetryPolicy.jitteredDelay(retryDelay))
            retryDelay = MarketRetryPolicy.nextDelay(retryDelay)
        }
    }

    private suspend fun monitorFreshness() {
        while (true) {
            delay(1_000)
            val now = SystemClock.elapsedRealtime()
            val wait = repository.rateLimitRemainingMillis()
            val waitSeconds = wait / 1000L + if (wait % 1000L > 0L) 1L else 0L
            val coolingDown = manualRefreshRemaining(now) > 0
            _state.update { current ->
                val candleReceivedAt = current.lastCandleReceivedAt
                val priceStale = current.connection == ConnectionState.LIVE && current.liveTickAt(now) == null
                val chartStale = current.chartConnection == ConnectionState.LIVE && candleReceivedAt != null &&
                    now - candleReceivedAt > MAX_TICK_AGE_MILLIS
                current.copy(
                    connection = if (priceStale) ConnectionState.STALE else current.connection,
                    chartConnection = if (chartStale) ConnectionState.STALE else current.chartConnection,
                    rateLimitSeconds = waitSeconds,
                    refreshCoolingDown = coolingDown
                )
            }
        }
    }

    private companion object {
        const val TAG = "PaperTradeMarket"
        const val CHART_TIMEOUT_MILLIS = 15_000L
        const val TRADE_TIMEOUT_MILLIS = 15_000L
        const val CACHE_WRITE_INTERVAL_MILLIS = 2_000L
        // Avoid resetting backoff on a flapping socket that emits one tick and dies.
        const val STABLE_CONNECTION_MILLIS = 30_000L
    }
}
