package com.next.papertrade.ui.trading

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.next.papertrade.domain.model.Trade
import com.next.papertrade.domain.model.TradeSide
import com.next.papertrade.domain.model.Wallet
import com.next.papertrade.ui.theme.Amber
import com.next.papertrade.ui.theme.Loss
import com.next.papertrade.ui.theme.Mint

@Composable
internal fun PortfolioValuation(wallet: Wallet, metrics: PortfolioMetrics, live: Boolean, valuationNote: String?, onRetry: () -> Unit, canRefresh: Boolean) {
    TradingPanel {
        Text("Total portfolio value", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(metrics.total?.let(::usd) ?: "—", style = MaterialTheme.typography.displaySmall)
        ChangeLabel(metrics)
        Text("Since starting with $10,000", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (wallet.btcBalance.signum() > 0 && !live) {
            InlineNotice(if (metrics.total == null) "Connect to retrieve a BTC price and value your portfolio."
                else "Estimated at the last known trade price. Not live.${valuationNote?.let { "\n$it" }.orEmpty()}", true, if (canRefresh) "Refresh market" else null, if (canRefresh) onRetry else null)
        }
    }
}

@Composable
internal fun AssetAllocation(wallet: Wallet, metrics: PortfolioMetrics) {
    TradingPanel {
        Text("Asset allocation", style = MaterialTheme.typography.titleMedium)
        val fraction = metrics.btcFraction
        if (fraction == null) {
            Text(if (metrics.total == null) "Allocation is unavailable without a BTC price." else "There is no portfolio value to allocate.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            // Only the graphic animates; holdings and valuation labels are never interpolated.
            val visualFraction by animateFloatAsState(fraction, animationSpec = tween(200), label = "allocation")
            val shown = visualFraction.coerceIn(0f, 1f)
            Row(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape)) {
                if (shown < 1f) Box(Modifier.weight(1f - shown).fillMaxHeight().background(Mint))
                if (shown > 0f) Box(Modifier.weight(shown).fillMaxHeight().background(Amber))
            }
            AllocationRow("USD", usd(wallet.usdBalance), Mint)
            AllocationRow("BTC", metrics.btcValue?.let(::usd) ?: "—", Amber)
        }
    }
}

@Composable
private fun AllocationRow(label: String, value: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        MetricRow(label, value)
    }
}

@Composable
internal fun HoldingsPanel(wallet: Wallet, metrics: PortfolioMetrics) {
    TradingPanel {
        Text("Holdings", style = MaterialTheme.typography.titleMedium)
        AssetHeading("$", "US Dollar", "USD", Mint)
        MetricRow("Available cash", usd(wallet.usdBalance))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        AssetHeading("₿", "Bitcoin", "BTC", Amber)
        MetricRow("Quantity", btcText(wallet.btcBalance))
        MetricRow("Market value", metrics.btcValue?.let(::usd) ?: "—")
    }
}

@Composable
internal fun AssetHeading(symbol: String, name: String, ticker: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(36.dp).background(color.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
            Text(symbol, color = color, style = MaterialTheme.typography.headlineSmall)
        }
        Column {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text(ticker, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun TradeRow(trade: Trade) {
    val isBuy = trade.side == TradeSide.BUY
    val color = if (isBuy) Mint else Loss
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).background(color.copy(alpha = 0.13f), MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
                Text(if (isBuy) "↙" else "↗", color = color, style = MaterialTheme.typography.headlineSmall)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (isBuy) "Bought BTC" else "Sold BTC", style = MaterialTheme.typography.titleMedium)
                Text(btcText(trade.quantityBtc), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(tradeUsd(trade.totalUsd), Modifier.weight(0.9f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.End)
        }
        MetricRow("Execution price", executionPriceText(trade.executionPrice))
        Text("#${trade.id} · ${tradeDate(trade.executedAtMillis)}", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
