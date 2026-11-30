package com.next.papertrade.ui.trading

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.next.papertrade.data.repository.MarketRepository
import com.next.papertrade.data.repository.WalletRepository
import com.next.papertrade.domain.model.Candle
import com.next.papertrade.domain.model.MarketTick
import com.next.papertrade.domain.model.Wallet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal enum class ConnectionState { CONNECTING, LIVE, STALE, RECONNECTING, PAUSED }

internal sealed interface WalletUiState {
    data object Loading : WalletUiState
    data class Ready(val wallet: Wallet) : WalletUiState
    data object Error : WalletUiState
}

internal data class MarketUiState(
    val candles: List<Candle> = emptyList(),
    val loadingHistory: Boolean = false,
    val historyError: String? = null,
    val latestTick: MarketTick? = null,
    val lastTickReceivedAt: Long? = null,
    val connection: ConnectionState = ConnectionState.PAUSED,
    val wallet: WalletUiState = WalletUiState.Loading
)

internal class MarketViewModel(
    private val repository: MarketRepository,
    private val walletRepository: WalletRepository
) : ViewModel() {
    private val _state = MutableStateFlow(MarketUiState())
    val state: StateFlow<MarketUiState> = _state.asStateFlow()
    private var session: Job? = null
    private var walletJob: Job? = null

    init {
        retryWallet()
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
                if (current.connection == ConnectionState.LIVE && receivedAt != null && now - receivedAt > 10_000L) {
                    current.copy(connection = ConnectionState.STALE)
                } else current
            }
        }
    }

    private companion object {
        const val TAG = "PaperTradeMarket"
    }
}
