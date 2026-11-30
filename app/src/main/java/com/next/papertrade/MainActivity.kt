package com.next.papertrade

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.next.papertrade.ui.theme.PaperTradeTheme
import com.next.papertrade.ui.trading.MarketScreen
import com.next.papertrade.ui.trading.MarketViewModel

class MainActivity : ComponentActivity() {
    private val marketViewModel by lazy {
        val container = (application as PaperTradeApplication).container
        val factory = viewModelFactory {
            initializer {
                MarketViewModel(container.marketRepository, container.walletRepository, container.tradingRepository,
                    container.marketPriceRepository)
            }
        }
        ViewModelProvider(this, factory)[MarketViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            PaperTradeTheme {
                val state by marketViewModel.state.collectAsStateWithLifecycle()
                MarketScreen(
                    state = state,
                    onRetry = marketViewModel::retry,
                    onWalletRetry = marketViewModel::retryWallet,
                    onLedgerRetry = marketViewModel::retryLedger,
                    onQuantityChange = marketViewModel::changeQuantity,
                    onOrder = marketViewModel::submitOrder
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        marketViewModel.start()
    }

    override fun onStop() {
        marketViewModel.stop()
        super.onStop()
    }
}
