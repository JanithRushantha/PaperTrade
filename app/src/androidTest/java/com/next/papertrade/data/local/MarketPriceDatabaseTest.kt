package com.next.papertrade.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.next.papertrade.data.repository.MarketPriceRepository
import com.next.papertrade.data.repository.TradingRepository
import com.next.papertrade.domain.model.MarketTick
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class MarketPriceDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun newestQuoteSurvivesReopeningAndOutOfOrderWrites() = runBlocking {
        val name = "papertrade-quotes-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, PaperTradeDatabase::class.java, name)
            .addMigrations(PaperTradeDatabase.MIGRATION_1_2).build()
        val latest = MarketTick(BigDecimal("60002.12345678"), 2000L, 3L)
        try {
            withTimeout(15_000) {
                val db = open()
                try {
                    val repository = MarketPriceRepository(db)
                    assertNull(repository.lastKnown())
                    repository.save(MarketTick(BigDecimal("60000"), 1000L, 1L))
                    repository.save(latest)
                    repository.save(MarketTick(BigDecimal("59999"), 1000L, 2L))
                    repository.save(MarketTick(BigDecimal("59998"), 2000L, 2L))
                    assertEquals(latest, repository.lastKnown())
                } finally { db.close() }
                val reopened = open()
                try { assertEquals(latest, MarketPriceRepository(reopened).lastKnown()) }
                finally { reopened.close() }
            }
        } finally { context.deleteDatabase(name) }
        Unit
    }

    @Test fun upgradeFromVersionOnePreservesWalletAndLedger() = runBlocking {
        val name = "papertrade-migrate-${UUID.randomUUID()}.db"
        try {
            withTimeout(15_000) {
                // Create the actual v1 table shapes without using the v2 Room-generated DAO.
                withContext(Dispatchers.IO) {
                    context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
                        old.execSQL("CREATE TABLE wallet (id INTEGER NOT NULL PRIMARY KEY, usdBalance TEXT NOT NULL, btcBalance TEXT NOT NULL)")
                        old.execSQL("CREATE TABLE trades (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, side TEXT NOT NULL, quantityBtc TEXT NOT NULL, executionPrice TEXT NOT NULL, totalUsd TEXT NOT NULL, executedAtMillis INTEGER NOT NULL)")
                        old.execSQL("CREATE INDEX index_trades_executedAtMillis ON trades (executedAtMillis)")
                        old.execSQL("INSERT INTO wallet VALUES (1, '9400.00', '0.01000000')")
                        old.execSQL("INSERT INTO trades VALUES (1, 'BUY', '0.01000000', '60000.00', '600.00', 1000)")
                        old.version = 1
                    }
                }
                val db = Room.databaseBuilder(context, PaperTradeDatabase::class.java, name)
                    .addMigrations(PaperTradeDatabase.MIGRATION_1_2).build()
                try {
                    assertEquals("9400.00", db.walletDao().getWallet()?.usdBalance)
                    assertEquals("0.01000000", db.walletDao().getWallet()?.btcBalance)
                    assertEquals(1L, TradingRepository(db).observeTrades().first().single().id)
                    val cache = MarketPriceRepository(db)
                    assertNull(cache.lastKnown())
                    val tick = MarketTick(BigDecimal("60100.25"), 2000L, 2L)
                    cache.save(tick)
                    assertEquals(tick, cache.lastKnown())
                } finally { db.close() }
            }
        } finally { context.deleteDatabase(name) }
        Unit
    }
}
