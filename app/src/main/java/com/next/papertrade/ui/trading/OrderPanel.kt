package com.next.papertrade.ui.trading

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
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
import kotlinx.coroutines.launch

/** Review is purely presentation. Only the explicit confirmation calls the ViewModel. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TradeOrderSheet(
    state: MarketUiState,
    side: TradeSide,
    onQuantityChange: (String) -> Unit,
    onOrder: (TradeSide) -> Unit,
    onDismiss: () -> Unit
) {
    val canDismiss by rememberUpdatedState(!state.submittingOrder)
    val latestDismiss by rememberUpdatedState(onDismiss)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || canDismiss })
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var closing by remember { mutableStateOf(false) }
    val close: () -> Unit = {
        if (canDismiss && !closing) {
            closing = true
            focus.clearFocus()
            scope.launch {
                try {
                    sheetState.hide()
                    if (!sheetState.isVisible) latestDismiss()
                } finally {
                    closing = false
                }
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = { if (canDismiss) latestDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("order-sheet"),
        sheetMaxWidth = 640.dp
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OrderPanel(state, side, closing, onQuantityChange, onOrder, close)
        }
    }
}

@Composable
private fun OrderPanel(
    state: MarketUiState,
    side: TradeSide,
    closing: Boolean,
    onQuantityChange: (String) -> Unit,
    onOrder: (TradeSide) -> Unit,
    onClose: () -> Unit
) {
    val isBuy = side == TradeSide.BUY
    val livePrice = state.latestTick?.price?.takeIf { state.connection == ConnectionState.LIVE }
    val quantity = remember(state.quantity) { TradingEngine.parseQuantity(state.quantity) }
    val estimate = livePrice?.let { price -> quantity?.multiply(price) }
    val wallet = (state.wallet as? WalletUiState.Ready)?.wallet
    val invalid = state.quantity.isNotBlank() && quantity == null
    val locked = state.submittingOrder || closing
    // The ViewModel and Room transaction still validate a fresh quote and committed balances.
    val affordable = if (isBuy) wallet != null && estimate != null && estimate <= wallet.usdBalance
        else wallet != null && quantity != null && quantity <= wallet.btcBalance
    val canSubmit = livePrice != null && wallet != null && !locked && quantity != null && affordable
    val maxQuantity = remember(wallet, livePrice, side) {
        if (wallet == null || livePrice == null) null
        else if (isBuy) TradingEngine.maxBuyQuantity(wallet, livePrice) else TradingEngine.maxSellQuantity(wallet)
    }
    val lastTrade = remember(state.ledger) { (state.ledger as? LedgerUiState.Ready)?.trades?.maxByOrNull { it.id } }
    val focus = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    // Never replay a confirmation haptic for a restored/already acknowledged message.
    var acknowledgedFeedback by rememberSaveable { mutableStateOf(state.orderFeedback?.message) }
    LaunchedEffect(state.orderFeedback) {
        val feedback = state.orderFeedback
        if (feedback != null && feedback.message != acknowledgedFeedback) {
            if (!feedback.isError) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            acknowledgedFeedback = feedback.message
        }
    }
    val sideColor = if (isBuy) Mint else Loss
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(if (isBuy) "Buy Bitcoin" else "Sell Bitcoin", style = MaterialTheme.typography.headlineSmall)
            Text("Simulated market order · BTC / USD", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = { focus.clearFocus(); onClose() }, enabled = !locked, modifier = Modifier.testTag("close-order")) {
            Text(if (state.orderFeedback?.isError == false) "Done" else "Close")
        }
    }
    if (wallet != null) {
        MetricRow(if (isBuy) "Available USD" else "Available BTC",
            if (isBuy) usd(wallet.usdBalance) else btcText(wallet.btcBalance))
    }
    MetricRow("Live price", livePrice?.let(::executionPriceText) ?: "Unavailable")
    OutlinedTextField(
        value = state.quantity,
        onValueChange = onQuantityChange,
        modifier = Modifier.fillMaxWidth().testTag("order-quantity"),
        enabled = !locked,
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
        FilterChip(
            selected = maxQuantity != null && quantity?.compareTo(maxQuantity) == 0,
            onClick = { maxQuantity?.let { onQuantityChange(it.stripTrailingZeros().toPlainString()) } },
            enabled = maxQuantity != null && !locked,
            label = { Text(if (isBuy) "Max buy" else "Max sell") },
            modifier = Modifier.testTag(if (isBuy) "order-max-buy" else "order-max-sell")
        )
        listOf("0.001", "0.01", "0.05").forEach { preset ->
            FilterChip(selected = quantity?.compareTo(BigDecimal(preset)) == 0,
                onClick = { onQuantityChange(preset) }, enabled = !locked, label = { Text(preset) })
        }
    }
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(if (isBuy) "Estimated cost" else "Estimated proceeds", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(estimate?.let(::tradeUsd) ?: "—", style = MaterialTheme.typography.headlineMedium)
            Text("Uses the live quote when you confirm. Estimates may change.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (livePrice == null) InlineNotice(
        if (state.timestampIssue) "Market timestamps are delayed or disagree with your device clock. Check automatic date and time. Trading is paused until a fresh quote arrives."
        else "Waiting for a fresh live price. Trading is paused.", true)
    if (livePrice != null && wallet != null && quantity != null && !affordable) {
        Text(if (isBuy) "Not enough USD to buy this quantity at the current price." else "Not enough BTC to sell this quantity.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    if (wallet == null) Text("Trading is available after your wallet loads.", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    state.orderFeedback?.let { feedback ->
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!feedback.isError) Text("Order filled", style = MaterialTheme.typography.titleMedium, color = Mint)
            InlineNotice(feedback.message, feedback.isError)
        }
    }
    Button(
        onClick = { focus.clearFocus(); onOrder(side) },
        enabled = canSubmit,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag(if (isBuy) "order-buy" else "order-sell"),
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(containerColor = if (isBuy) Mint else MaterialTheme.colorScheme.errorContainer,
            contentColor = if (isBuy) MintInk else sideColor)
    ) { Text(if (state.submittingOrder) "Executing local order…" else if (isBuy) "Confirm buy" else "Confirm sell") }
    if (state.submittingOrder) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (lastTrade != null) {
        Text("Last filled order #${lastTrade.id} · ${if (lastTrade.side == TradeSide.BUY) "Buy" else "Sell"} ${btcText(lastTrade.quantityBtc)}",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text("Check Activity before retrying an interrupted order. No real funds, fees or slippage. USD totals are rounded only for display.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
