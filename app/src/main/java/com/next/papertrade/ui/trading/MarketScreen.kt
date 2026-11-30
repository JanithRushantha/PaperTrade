package com.next.papertrade.ui.trading

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import com.next.papertrade.domain.TradingEngine
import com.next.papertrade.domain.model.Trade
import com.next.papertrade.domain.model.TradeSide
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun MarketScreen(
    state: MarketUiState,
    onRetry: () -> Unit,
    onWalletRetry: () -> Unit,
    onLedgerRetry: () -> Unit,
    onQuantityChange: (String) -> Unit,
    onOrder: (TradeSide) -> Unit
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
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets).imePadding(),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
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
                    OrderCard(state, onQuantityChange, onOrder)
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
                }
            }
            item { Text("Trade history", style = MaterialTheme.typography.titleMedium) }
            when (val ledger = state.ledger) {
                LedgerUiState.Loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                LedgerUiState.Error -> item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Couldn't load trade history.", color = MaterialTheme.colorScheme.error)
                        OutlinedButton(onClick = onLedgerRetry) { Text("Retry history") }
                    }
                }
                is LedgerUiState.Ready -> {
                    if (ledger.trades.isEmpty()) {
                        item { Text("No trades yet. Your simulated orders will appear here.") }
                    } else {
                        items(ledger.trades, key = { it.id }) { trade -> TradeCard(trade) }
                    }
                }
            }
            item {
                Text("Public Binance market data. No real funds or orders.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun OrderCard(
    state: MarketUiState,
    onQuantityChange: (String) -> Unit,
    onOrder: (TradeSide) -> Unit
) {
    val livePrice = state.latestTick?.price?.takeIf { state.connection == ConnectionState.LIVE }
    val quantity = TradingEngine.parseQuantity(state.quantity)
    val estimate = livePrice?.let { price -> quantity?.multiply(price) }
    val canSubmit = livePrice != null && state.wallet is WalletUiState.Ready &&
        !state.submittingOrder && state.quantity.isNotBlank()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Market order", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = state.quantity,
                onValueChange = onQuantityChange,
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.submittingOrder,
                singleLine = true,
                label = { Text("BTC quantity") },
                placeholder = { Text("0.01") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                supportingText = { Text("Up to 8 decimal places") }
            )
            Text("Estimated total: ${estimate?.let(::tradeUsd) ?: "—"}",
                style = MaterialTheme.typography.bodyMedium)
            Text("Uses the latest live price at tap. No fees or real funds. USD amounts are rounded for display.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (livePrice == null) {
                Text("Waiting for a fresh live price. Trading is paused.", color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { onOrder(TradeSide.BUY) }, enabled = canSubmit,
                    modifier = Modifier.weight(1f)) { Text("Buy BTC") }
                OutlinedButton(onClick = { onOrder(TradeSide.SELL) }, enabled = canSubmit,
                    modifier = Modifier.weight(1f)) { Text("Sell BTC") }
            }
            if (state.submittingOrder) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.orderFeedback?.let { feedback ->
                Text(feedback.message, color = if (feedback.isError) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun TradeCard(trade: Trade) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (trade.side == TradeSide.BUY) "Bought BTC" else "Sold BTC",
                    fontWeight = FontWeight.SemiBold)
                Text(tradeUsd(trade.totalUsd), fontWeight = FontWeight.Medium)
            }
            Text("${trade.quantityBtc.toPlainString()} BTC @ ${trade.executionPrice.stripTrailingZeros().toPlainString()} USD/BTC",
                style = MaterialTheme.typography.bodyMedium)
            Text(tradeTimeFormatter.format(Instant.ofEpochMilli(trade.executedAtMillis)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private val tradeTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm:ss", Locale.US)
    .withZone(ZoneId.systemDefault())

// A one-satoshi trade can be worth less than a cent; don't present it as a zero-value order.
private fun tradeUsd(value: BigDecimal): String =
    if (value.signum() > 0 && value < BigDecimal("0.01")) "Less than $0.01" else usd(value)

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
