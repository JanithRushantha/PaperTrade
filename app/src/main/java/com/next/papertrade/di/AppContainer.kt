package com.next.papertrade.di

import android.content.Context
import androidx.room.Room
import com.next.papertrade.data.local.PaperTradeDatabase
import com.next.papertrade.data.repository.MarketRepository
import com.next.papertrade.data.repository.MarketPriceRepository
import com.next.papertrade.data.repository.WalletRepository
import com.next.papertrade.data.repository.TradingRepository

/** Application-scoped dependencies; one database and HTTP client for the process. */
internal class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: PaperTradeDatabase by lazy {
        Room.databaseBuilder(appContext, PaperTradeDatabase::class.java, "papertrade.db")
            .addMigrations(PaperTradeDatabase.MIGRATION_1_2)
            .build()
    }
    val marketRepository by lazy { MarketRepository() }
    val marketPriceRepository by lazy { MarketPriceRepository(database) }
    val walletRepository by lazy { WalletRepository(database.walletDao()) }
    val tradingRepository by lazy { TradingRepository(database) }
}
