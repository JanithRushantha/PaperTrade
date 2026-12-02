package com.next.papertrade.ui.trading

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.next.papertrade.domain.model.TradeSide
import java.math.BigDecimal
import com.next.papertrade.ui.theme.Loss
import com.next.papertrade.ui.theme.Mint
import com.next.papertrade.ui.theme.MintInk

/** A single ViewModel owns the market session, wallet and orders across all three tabs. */
@Composable
internal fun MarketScreen(
    state: MarketUiState,
    onRetry: () -> Unit,
    onWalletRetry: () -> Unit,
    onLedgerRetry: () -> Unit,
    onQuantityChange: (String) -> Unit,
    onOrder: (TradeSide) -> Unit
) {
    var tabName by rememberSaveable { mutableStateOf(TradingTab.TRADE.name) }
    val tab = TradingTab.valueOf(tabName)
    var orderSideName by rememberSaveable { mutableStateOf<String?>(null) }
    val orderSide = orderSideName?.let { TradeSide.valueOf(it) }
    val openOrder: (TradeSide) -> Unit = { side ->
        if (!state.submittingOrder && orderSide == null) {
            // Keep the draft, but don't show feedback from an earlier submission.
            onQuantityChange(state.quantity)
            orderSideName = side.name
        }
    }
    val savedTabs = rememberSaveableStateHolder()
    val quote = state.valuationTick
    val price = quote?.price
    val live = state.connection == ConnectionState.LIVE && state.latestTick != null
    val priceSource = when {
        live -> "Live trade price"
        quote != null -> "Last known trade price · not live"
        else -> "Waiting for live trade price"
    }
    val valuationNote = if (!live && quote != null) "As of ${tradeDate(quote.tradeTimeMillis)} (local time)" else null
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    BackHandler(enabled = tab != TradingTab.TRADE) { tabName = TradingTab.TRADE.name }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Column(Modifier.fillMaxWidth().windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                )) {
                    Row(
                        Modifier.align(Alignment.CenterHorizontally).widthIn(max = 680.dp).fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BrandMark()
                        Column(Modifier.weight(1f)) {
                            Text("PaperTrade", style = MaterialTheme.typography.titleLarge)
                            Text("Paper trading · BTC/USD", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        ConnectionLabel(state.connection)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        },
        bottomBar = {
            if (!keyboardVisible) {
                Column {
                    if (tab == TradingTab.TRADE) {
                        TradeActionBar(state, openOrder)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                        TradingTab.entries.forEach { destination ->
                            NavigationBarItem(
                                selected = tab == destination,
                                onClick = { tabName = destination.name },
                                icon = { TabGlyph(destination) },
                                label = { Text(destination.label) },
                                modifier = Modifier.testTag("tab-${destination.name.lowercase()}"),
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets).imePadding(), contentAlignment = Alignment.TopCenter) {
            savedTabs.SaveableStateProvider(tab.name) {
                when (tab) {
                    TradingTab.TRADE -> TradingPage(state, price, live, priceSource, valuationNote, onRetry, onWalletRetry)
                    TradingTab.PORTFOLIO -> PortfolioPage(state, price, live, valuationNote, onWalletRetry, onRetry,
                        onTrade = { tabName = TradingTab.TRADE.name })
                    TradingTab.ACTIVITY -> ActivityPage(state.ledger, onLedgerRetry,
                        onTrade = { tabName = TradingTab.TRADE.name })
                }
            }
        }
    }
    if (orderSide != null) {
        TradeOrderSheet(state, orderSide, onQuantityChange, onOrder) {
            if (!state.submittingOrder) orderSideName = null
        }
    }
}

/** These buttons open a review form only; the sheet's confirmation executes an order. */
@Composable
private fun TradeActionBar(state: MarketUiState, onOpen: (TradeSide) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (state.connection != ConnectionState.LIVE || state.latestTick == null) {
                    Text("Trading paused · fresh price required", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { onOpen(TradeSide.BUY) }, enabled = !state.submittingOrder,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("open-buy"),
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = MintInk)) {
                        Text("Buy BTC")
                    }
                    Button(onClick = { onOpen(TradeSide.SELL) }, enabled = !state.submittingOrder,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("open-sell"),
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = Loss)) {
                        Text("Sell BTC")
                    }
                }
            }
        }
    }
}

@Composable
private fun TradingPage(
    state: MarketUiState,
    price: BigDecimal?,
    live: Boolean,
    priceSource: String,
    valuationNote: String?,
    onRetry: () -> Unit,
    onWalletRetry: () -> Unit
) {
    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = Modifier.widthIn(max = 680.dp).fillMaxSize().testTag("trade-content"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.rateLimitSeconds > 0L) {
            item("rate-limit") {
                InlineNotice("Exchange rate limit. New requests resume automatically in ${state.rateLimitSeconds}s.", true)
            }
        }
        item("market") {
            MarketChartCard(
                candles = state.candles,
                connection = state.chartConnection,
                loadingHistory = state.loadingHistory,
                historyError = state.historyError,
                price = price,
                priceSource = if (valuationNote != null) "$priceSource\n$valuationNote" else priceSource,
                priceLive = live
            )
        }
        item("summary") {
            WalletSummary(state.wallet, price, live, valuationNote, onWalletRetry)
        }
        item("connection") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = onRetry, modifier = Modifier.fillMaxWidth(),
                    enabled = state.rateLimitSeconds == 0L && !state.refreshCoolingDown) {
                    Text(if (state.rateLimitSeconds > 0L || state.refreshCoolingDown) "Refresh temporarily unavailable" else "Reconnect and refresh")
                }
                Text("Simulated market orders only. Public Binance BTCUSDT data is displayed as USD. No real funds, fees or slippage.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun WalletSummary(
    state: WalletUiState,
    price: BigDecimal?,
    live: Boolean,
    valuationNote: String?,
    onRetry: () -> Unit
) {
    TradingPanel {
        when (state) {
            WalletUiState.Loading -> {
                Text("Portfolio value", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            WalletUiState.Error -> InlineNotice("Couldn't load your local wallet.", true, "Retry wallet", onRetry)
            is WalletUiState.Ready -> {
                val metrics = remember(state.wallet, price) { PortfolioMetrics.from(state.wallet, price) }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Portfolio value", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(metrics.total?.let(::usd) ?: "—", style = MaterialTheme.typography.headlineMedium)
                    ChangeLabel(metrics)
                    if (state.wallet.btcBalance.signum() > 0 && !live) {
                        Text(if (metrics.total != null) "Estimated · not live${valuationNote?.let { "\n$it" }.orEmpty()}" else "Waiting for BTC price",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                MetricRow("Available USD", usd(state.wallet.usdBalance))
                MetricRow("BTC holdings", btcText(state.wallet.btcBalance))
            }
        }
    }
}

@Composable
private fun PortfolioPage(
    state: MarketUiState,
    price: BigDecimal?,
    live: Boolean,
    valuationNote: String?,
    onWalletRetry: () -> Unit,
    onRetry: () -> Unit,
    onTrade: () -> Unit
) {
    val readyWallet = (state.wallet as? WalletUiState.Ready)?.wallet
    val portfolio = remember(readyWallet, price) { readyWallet?.let { PortfolioMetrics.from(it, price) } }
    LazyColumn(
        state = rememberLazyListState(),
        modifier = Modifier.widthIn(max = 680.dp).fillMaxSize().testTag("portfolio-content"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item("heading") { SectionHeading("Your portfolio", "Track your simulated holdings and performance.") }
        when (val wallet = state.wallet) {
            WalletUiState.Loading -> item("loading") { TradingPanel { Text("Loading wallet…"); LinearProgressIndicator(Modifier.fillMaxWidth()) } }
            WalletUiState.Error -> item("error") { InlineNotice("Couldn't load your local wallet.", true, "Retry wallet", onWalletRetry) }
            is WalletUiState.Ready -> {
                val metrics = checkNotNull(portfolio)
                item("valuation") { PortfolioValuation(wallet.wallet, metrics, live, valuationNote, onRetry,
                    canRefresh = state.rateLimitSeconds == 0L && !state.refreshCoolingDown) }
                item("allocation") { AssetAllocation(wallet.wallet, metrics) }
                item("holdings") { HoldingsPanel(wallet.wallet, metrics) }
                item("trade-action") { Button(onClick = onTrade, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Trade Bitcoin") } }
            }
        }
        item("note") {
            Text("Portfolio change is measured against your original $10,000 simulated balance. It is not realized profit or investment advice.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ActivityPage(ledger: LedgerUiState, onRetry: () -> Unit, onTrade: () -> Unit) {
    var filterName by rememberSaveable { mutableStateOf(TradeFilter.ALL.name) }
    val filter = TradeFilter.valueOf(filterName)
    val filtered = remember(ledger, filter) {
        (ledger as? LedgerUiState.Ready)?.let { filter.apply(it.trades) }.orEmpty()
    }
    LazyColumn(
        state = rememberLazyListState(),
        modifier = Modifier.widthIn(max = 680.dp).fillMaxSize().testTag("activity-content"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item("heading") { SectionHeading("Trade history", "Filled market orders · stored on this device.") }
        when (ledger) {
            LedgerUiState.Loading -> item("loading") { TradingPanel { Text("Loading trades…"); LinearProgressIndicator(Modifier.fillMaxWidth()) } }
            LedgerUiState.Error -> item("error") { InlineNotice("Couldn't load trade history.", true, "Retry history", onRetry) }
            is LedgerUiState.Ready -> {
                item("filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TradeFilter.entries.forEach { option ->
                                FilterChip(selected = filter == option, onClick = { filterName = option.name },
                                    label = { Text(option.label) }, modifier = Modifier.testTag("filter-${option.name.lowercase()}"))
                            }
                        }
                        Text("${filtered.size} of ${ledger.trades.size} orders", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (filtered.isEmpty()) {
                    item("empty") {
                        TradingPanel {
                            Text(if (ledger.trades.isEmpty()) "No trades yet" else "No ${filter.label.lowercase()} yet", style = MaterialTheme.typography.titleMedium)
                            Text(if (ledger.trades.isEmpty()) "Place a simulated market order to start your activity." else "Choose another filter to view your orders.",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (ledger.trades.isEmpty()) Button(onClick = onTrade) { Text("Start trading") }
                            else TextButton(onClick = { filterName = TradeFilter.ALL.name }) { Text("Show all trades") }
                        }
                    }
                } else {
                    items(filtered, key = { "trade-${it.id}" }) { trade -> TradeRow(trade) }
                }
            }
        }
    }
}
