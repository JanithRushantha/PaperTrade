package com.next.papertrade.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [WalletEntity::class, TradeEntity::class],
    version = 1,
    exportSchema = true
)
abstract class PaperTradeDatabase : RoomDatabase() {
    abstract fun walletDao(): WalletDao
    abstract fun tradeDao(): TradeDao
}
