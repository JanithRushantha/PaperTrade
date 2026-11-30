package com.next.papertrade.ui.trading

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.next.papertrade.domain.TradingEngine
import com.next.papertrade.domain.model.TradeSide
import com.next.papertrade.ui.theme.Loss
import com.next.papertrade.ui.theme.Mint
import com.next.papertrade.ui.theme.MintInk
import java.math.BigDecimal

@Composable
internal fun OrderPanel(state: MarketUiState, onQuantityChange: (String) -> Unit, onOrder: (TradeSide) -> Unit) {
    val livePrice = state.latestTick?.price?.takeIf { state.connection == ConnectionState.LIVE }
    val quantity = TradingEngine.parseQuantity(state.quantity)
    val estimate = livePrice?.let { price -> quantity?.multiply(price) }
    val wallet = (state.wallet as? WalletUiState.Ready)?.wallet
    val invalid = state.quantity.isNotBlank() && quantity == null
    // The ViewModel remains the authoritative validator, including fresh-price and balance checks.
    val canSubmit = livePrice != null && wallet != null && !state.submittingOrder && quantity != null
    val focus = LocalFocusManager.current
    TradingPanel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Market order", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            Text("BTC / USD", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (wallet != null) {
            MetricRow("Available USD", usd(wallet.usdBalance))
            MetricRow("Available BTC", btcText(wallet.btcBalance))
        }
        OutlinedTextField(
            value = state.quantity,
            onValueChange = onQuantityChange,
            modifier = Modifier.fillMaxWidth().testTag("order-quantity"),
            enabled = !state.submittingOrder,
            singleLine = true,
            isError = invalid,
            label = { Text("BTC quantity") },
            placeholder = { Text("0.01") },
            suffix = { Text("BTC") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            supportingText = { Text(if (invalid) "Enter a positive amount with up to 8 decimal places." else "Up to 8 decimal places") }
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("0.001", "0.01", "0.05").forEach { preset ->
                FilterChip(
                    selected = quantity?.compareTo(BigDecimal(preset)) == 0,
                    onClick = { onQuantityChange(preset) },
                    enabled = !state.submittingOrder,
                    label = { Text(preset) }
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        MetricRow("Estimated total", estimate?.let(::tradeUsd) ?: "—")
        if (livePrice == null) InlineNotice("Waiting for a fresh live price. Trading is paused. Check your connection and automatic device time.", true)
        if (wallet == null) Text("Trading is available after your wallet loads.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { focus.clearFocus(); onOrder(TradeSide.BUY) },
                enabled = canSubmit,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("order-buy"),
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = MintInk)
            ) { Text("Buy BTC") }
            OutlinedButton(
                onClick = { focus.clearFocus(); onOrder(TradeSide.SELL) },
                enabled = canSubmit,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("order-sell"),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, if (canSubmit) Loss.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Loss)
            ) { Text("Sell BTC") }
        }
        if (state.submittingOrder) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Executing local order…", style = MaterialTheme.typography.bodySmall)
        }
        state.orderFeedback?.let { feedback ->
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                InlineNotice(feedback.message, feedback.isError)
            }
        }
        Text("Orders use the latest live price at tap. USD totals are rounded only for display.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
