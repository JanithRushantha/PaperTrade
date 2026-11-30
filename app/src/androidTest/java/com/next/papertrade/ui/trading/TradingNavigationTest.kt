package com.next.papertrade.ui.trading

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.next.papertrade.domain.model.MarketTick
import com.next.papertrade.domain.model.Trade
import com.next.papertrade.domain.model.TradeSide
import com.next.papertrade.domain.model.Wallet
import com.next.papertrade.ui.theme.PaperTradeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

class TradingNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun portfolioAndActivityTabsExposeTheirContent() {
        val state = mutableStateOf(readyState())
        show(state)
        compose.onNodeWithTag("tab-portfolio").performClick()
        compose.onNodeWithText("Your portfolio").assertIsDisplayed()
        compose.onNodeWithTag("portfolio-content").performScrollToNode(hasText("Asset allocation"))
        compose.onNodeWithText("Asset allocation").assertIsDisplayed()
        compose.onNodeWithTag("tab-activity").performClick()
        compose.onNodeWithText("Trade history").assertIsDisplayed()
        compose.onNodeWithText("No trades yet").assertIsDisplayed()
        compose.onNodeWithTag("tab-trade").performClick()
        compose.onNodeWithTag("trade-content").assertIsDisplayed()
    }

    @Test fun activityFilterShowsOnlyRequestedSide() {
        val trades = listOf(trade(2, TradeSide.BUY), trade(1, TradeSide.SELL))
        show(mutableStateOf(readyState().copy(ledger = LedgerUiState.Ready(trades))))
        compose.onNodeWithTag("tab-activity").performClick()
        compose.onNodeWithTag("filter-buy").performClick()
        compose.onNodeWithText("Bought BTC").assertExists()
        compose.onNodeWithText("Sold BTC").assertDoesNotExist()
        compose.onNodeWithTag("filter-sell").performClick()
        compose.onNodeWithText("Sold BTC").assertExists()
        compose.onNodeWithText("Bought BTC").assertDoesNotExist()
    }

    @Test fun orderButtonsForwardTheCorrectSideAndDisableWhenOffline() {
        val state = mutableStateOf(readyState().copy(quantity = "0.01"))
        val submitted = mutableListOf<TradeSide>()
        show(state) { submitted.add(it) }
        compose.onNodeWithTag("trade-content").performScrollToNode(hasTestTag("order-buy"))
        compose.onNodeWithTag("order-buy").assertIsEnabled().performClick()
        compose.onNodeWithTag("order-sell").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf(TradeSide.BUY, TradeSide.SELL), submitted)
            state.value = state.value.copy(connection = ConnectionState.STALE)
        }
        compose.onNodeWithTag("order-buy").assertIsNotEnabled()
        compose.onNodeWithTag("order-sell").assertIsNotEnabled()
    }

    @Test fun walletAndLedgerErrorsProvideRetryActions() {
        val state = mutableStateOf(readyState().copy(wallet = WalletUiState.Error, ledger = LedgerUiState.Error))
        show(state)
        compose.onNodeWithTag("tab-portfolio").performClick()
        compose.onNodeWithText("Retry wallet").assertIsDisplayed()
        compose.onNodeWithTag("tab-activity").performClick()
        compose.onNodeWithText("Retry history").assertIsDisplayed()
    }

    @Test fun cachedValuationRemainsVisibleButOrdersAreDisabled() {
        val cached = readyState().latestTick!!
        val state = mutableStateOf(readyState().copy(latestTick = null, cachedTick = cached,
            connection = ConnectionState.RECONNECTING, lastTickReceivedAt = null, quantity = "0.01"))
        show(state)
        compose.onNodeWithTag("tab-portfolio").performClick()
        compose.onNodeWithText("$9,600.00").assertIsDisplayed()
        compose.onNodeWithText("Not live.", substring = true).assertExists()
        compose.onNodeWithTag("tab-trade").performClick()
        compose.onNodeWithTag("trade-content").performScrollToNode(hasTestTag("order-buy"))
        compose.onNodeWithTag("order-buy").assertIsNotEnabled()
        compose.onNodeWithTag("order-sell").assertIsNotEnabled()
    }

    @Test fun malformedQuantityDisablesOrderControls() {
        show(mutableStateOf(readyState().copy(quantity = "0.000000001")))
        compose.onNodeWithTag("trade-content").performScrollToNode(hasTestTag("order-buy"))
        compose.onNodeWithTag("order-buy").assertIsNotEnabled()
        compose.onNodeWithTag("order-sell").assertIsNotEnabled()
    }

    private fun show(state: androidx.compose.runtime.MutableState<MarketUiState>, onOrder: (TradeSide) -> Unit = {}) {
        compose.setContent {
            PaperTradeTheme {
                MarketScreen(state.value, {}, {}, {}, { state.value = state.value.copy(quantity = it) }, onOrder)
            }
        }
    }

    private fun readyState() = MarketUiState(
        latestTick = MarketTick(BigDecimal("60000"), 1L, 1L),
        lastTickReceivedAt = 1L,
        connection = ConnectionState.LIVE,
        wallet = WalletUiState.Ready(Wallet(BigDecimal("9000.00"), BigDecimal("0.01"))),
        ledger = LedgerUiState.Ready(emptyList())
    )

    private fun trade(id: Long, side: TradeSide) = Trade(id, side, BigDecimal("0.01"), BigDecimal("60000"), BigDecimal("600"), id)
}
