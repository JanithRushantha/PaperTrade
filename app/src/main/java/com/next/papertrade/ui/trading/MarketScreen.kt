package com.next.papertrade.ui.trading

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

@Composable
internal fun MarketScreen(
    state: MarketUiState,
    onRetry: () -> Unit,
    onWalletRetry: () -> Unit
) {
    val price = state.latestTick?.price ?: state.candles.lastOrNull()?.close
    val live = state.connection == ConnectionState.LIVE
    val status = when (state.connection) {
        ConnectionState.CONNECTING -> "Connecting"
        ConnectionState.LIVE -> "Live"
        ConnectionState.STALE -> "Stale price"
        ConnectionState.RECONNECTING -> "Reconnecting"
        ConnectionState.PAUSED -> "Paused"
    }
    Scaffold { insets ->
        Column(
            modifier = Modifier.fillMaxSize().padding(insets)
                .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text("PaperTrade", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(status, color = if (live) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("SIMULATED TRADING", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            WalletCard(
                state = state.wallet,
                price = price,
                live = live,
                onRetry = onWalletRetry
            )
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Bitcoin / USD", style = MaterialTheme.typography.titleMedium)
                    Text(price?.let(::usd) ?: "\u2014", style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.SemiBold)
                    Text(
                        when {
                            live -> "Live market price"
                            state.latestTick != null -> "Last received price (not live)"
                            price != null -> "Historical candle close (not live)"
                            else -> "Waiting for market data"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text("Market history", style = MaterialTheme.typography.titleMedium)
            if (state.loadingHistory) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.historyError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            state.candles.lastOrNull()?.let { candle ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("${state.candles.size} one-minute candles loaded",
                            style = MaterialTheme.typography.bodyMedium)
                        Text("Most recent REST candle", color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium)
                        CandleValue("Open", candle.open)
                        CandleValue("High", candle.high)
                        CandleValue("Low", candle.low)
                        CandleValue("Close", candle.close)
                    }
                }
            }
            OutlinedButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
                Text("Reconnect and refresh")
            }
            Text("Public Binance market data. No real funds or orders.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WalletCard(
    state: WalletUiState,
    price: BigDecimal?,
    live: Boolean,
    onRetry: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Total portfolio value", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            when (state) {
                WalletUiState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                WalletUiState.Error -> {
                    Text("Couldn't load your local wallet.", color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = onRetry) { Text("Retry wallet") }
                }
                is WalletUiState.Ready -> {
                    val wallet = state.wallet
                    val total = wallet.portfolioValue(price)
                    Text(total?.let(::usd) ?: "\u2014",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.SemiBold)
                    Text(
                        when {
                            wallet.btcBalance.signum() == 0 -> "Simulated USD holdings"
                            live -> "Based on live BTC price"
                            total != null -> "Estimate at last available price (not live)"
                            else -> "Waiting for BTC price"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    CandleValue("Available USD", wallet.usdBalance)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Bitcoin holdings", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${wallet.btcBalance.toPlainString()} BTC", fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun CandleValue(label: String, price: BigDecimal) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(usd(price), fontWeight = FontWeight.Medium)
    }
}

private fun usd(value: BigDecimal): String = NumberFormat.getCurrencyInstance(Locale.US).format(value)
