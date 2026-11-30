package com.next.papertrade.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [WalletEntity::class, TradeEntity::class, MarketPriceEntity::class],
    version = 2,
    exportSchema = true
)
abstract class PaperTradeDatabase : RoomDatabase() {
    abstract fun walletDao(): WalletDao
    abstract fun tradeDao(): TradeDao
    abstract fun marketPriceDao(): MarketPriceDao

    companion object {
        // Wallet and ledger remain untouched, including users upgrading from Patch 05.
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS `market_price` (
                    `id` INTEGER NOT NULL, `price` TEXT NOT NULL,
                    `tradeTimeMillis` INTEGER NOT NULL, `tradeId` INTEGER NOT NULL,
                    PRIMARY KEY(`id`))""")
            }
        }
    }
}
