package com.next.papertrade.ui.trading

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.next.papertrade.domain.model.Candle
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

    @Test fun openingSheetDoesNotTradeAndConfirmationForwardsOnlySelectedSide() {
        val state = mutableStateOf(readyState().copy(quantity = "0.01"))
        val submitted = mutableListOf<TradeSide>()
        show(state) { submitted.add(it) }
        openSheet(TradeSide.BUY)
        compose.runOnIdle { assertEquals(emptyList<TradeSide>(), submitted) }
        compose.onNodeWithTag("order-sell").assertDoesNotExist()
        orderButton(TradeSide.BUY).assertIsEnabled().performClick()
        closeSheet()
        openSheet(TradeSide.SELL)
        compose.onNodeWithTag("order-buy").assertDoesNotExist()
        orderButton(TradeSide.SELL).assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf(TradeSide.BUY, TradeSide.SELL), submitted)
            state.value = state.value.copy(connection = ConnectionState.STALE)
        }
        orderButton(TradeSide.SELL).assertIsNotEnabled()
        closeSheet()
        openSheet(TradeSide.BUY)
        orderButton(TradeSide.BUY).assertIsNotEnabled()
    }

    @Test fun submissionLocksConfirmationAndCloseUntilFinished() {
        val state = mutableStateOf(readyState().copy(quantity = "0.01"))
        show(state) { state.value = state.value.copy(submittingOrder = true) }
        openSheet(TradeSide.BUY)
        orderButton(TradeSide.BUY).performClick()
        orderButton(TradeSide.BUY).assertIsNotEnabled()
        compose.onNodeWithTag("close-order").performScrollTo().assertIsNotEnabled()
        compose.runOnIdle {
            state.value = state.value.copy(submittingOrder = false, quantity = "",
                orderFeedback = OrderFeedback("Order #8 filled", false))
        }
        compose.onNodeWithText("Order filled").performScrollTo().assertIsDisplayed()
        orderButton(TradeSide.BUY).assertIsNotEnabled()
        closeSheet()
        compose.onNodeWithTag("open-buy").assertIsDisplayed()
    }

    @Test fun candleDetailsExpandAndCollapseWithoutLeavingTradeScreen() {
        val price = BigDecimal("60000")
        val candles = listOf(Candle(60_000L, price, price, price, price, 119_999L))
        show(mutableStateOf(readyState().copy(candles = candles)))
        compose.onNodeWithTag("candle-details").performScrollTo()
        compose.onNodeWithText("High", substring = false).assertDoesNotExist()
        compose.onNodeWithTag("candle-details").performClick()
        compose.onNodeWithText("High", substring = false).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("candle-details").performScrollTo().performClick()
        compose.onNodeWithText("High", substring = false).assertDoesNotExist()
        compose.onNodeWithTag("open-buy").assertIsDisplayed()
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
        openSheet(TradeSide.BUY)
        orderButton(TradeSide.BUY).assertIsNotEnabled()
        closeSheet()
        openSheet(TradeSide.SELL)
        orderButton(TradeSide.SELL).assertIsNotEnabled()
    }

    @Test fun malformedQuantityDisablesOrderControls() {
        show(mutableStateOf(readyState().copy(quantity = "0.000000001")))
        openSheet(TradeSide.BUY)
        orderButton(TradeSide.BUY).assertIsNotEnabled()
        closeSheet()
        openSheet(TradeSide.SELL)
        orderButton(TradeSide.SELL).assertIsNotEnabled()
    }

    @Test fun changingPriceUpdatesBuyAffordabilityWithoutChangingSellAffordability() {
        val state = mutableStateOf(readyState().copy(quantity = "0.15"))
        show(state)
        openSheet(TradeSide.SELL)
        orderButton(TradeSide.SELL).assertIsNotEnabled()
        closeSheet()
        openSheet(TradeSide.BUY)
        orderButton(TradeSide.BUY).assertIsEnabled()
        compose.runOnIdle {
            state.value = state.value.copy(latestTick = MarketTick(BigDecimal("100000"), 2L, 2L))
        }
        orderButton(TradeSide.BUY).assertIsNotEnabled()
        compose.onNodeWithText("Not enough USD to buy this quantity at the current price.").assertExists()
        closeSheet()
        openSheet(TradeSide.SELL)
        orderButton(TradeSide.SELL).assertIsNotEnabled()
    }

    @Test fun maxSellUsesExistingHoldingsAndLastFilledOrderReferenceIsVisible() {
        val state = mutableStateOf(readyState().copy(ledger = LedgerUiState.Ready(listOf(trade(7, TradeSide.BUY)))))
        show(state)
        openSheet(TradeSide.SELL)
        compose.onNodeWithTag("order-max-sell").performClick()
        compose.runOnIdle { assertEquals("0.01", state.value.quantity) }
        compose.onNodeWithText("Last filled order #7", substring = true).assertExists()
    }

    private fun openSheet(side: TradeSide) {
        compose.onNodeWithTag(if (side == TradeSide.BUY) "open-buy" else "open-sell").performClick()
        compose.onNodeWithTag("order-sheet").assertExists()
    }

    private fun closeSheet() {
        compose.onNodeWithTag("close-order").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("order-sheet").assertDoesNotExist()
    }

    private fun orderButton(side: TradeSide): SemanticsNodeInteraction =
        compose.onNodeWithTag(if (side == TradeSide.BUY) "order-buy" else "order-sell").performScrollTo()

    private fun show(state: androidx.compose.runtime.MutableState<MarketUiState>, onOrder: (TradeSide) -> Unit = {}) {
        compose.setContent {
            PaperTradeTheme {
                MarketScreen(state.value, {}, {}, {}, { state.value = state.value.copy(quantity = it, orderFeedback = null) }, onOrder)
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
