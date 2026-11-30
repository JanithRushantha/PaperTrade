package com.next.papertrade.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.next.papertrade.data.repository.TradingRepository
import com.next.papertrade.domain.model.MarketTick
import com.next.papertrade.domain.model.TradeResult
import com.next.papertrade.domain.model.TradeSide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class TradingDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val price = BigDecimal("60000.25")

    @Test
    fun buyAndSellPersistTogetherAndSurviveReopening() = runBlocking {
        val name = "papertrade-trading-${UUID.randomUUID()}.db"
        fun openDb() = Room.databaseBuilder(context, PaperTradeDatabase::class.java, name).build()
        try {
            withTimeout(15_000) {
                val firstDb = openDb()
                try {
                    val repository = TradingRepository(firstDb)
                    val buy = repository.execute(TradeSide.BUY, "0.1", MarketTick(price, 1000L, 1L), 1000L) as TradeResult.Filled
                    assertTrue(buy.trade.id > 0)
                    val sell = repository.execute(TradeSide.SELL, "0.05", MarketTick(BigDecimal("62000"), 2000L, 2L), 2000L) as TradeResult.Filled
                    assertTrue(sell.trade.id > buy.trade.id)
                    assertDecimal("7099.975", sell.wallet.usdBalance)
                    assertDecimal("0.05", sell.wallet.btcBalance)
                } finally {
                    firstDb.close()
                }
                val reopened = openDb()
                try {
                    val wallet = checkNotNull(reopened.walletDao().getWallet()).toDomain()
                    assertDecimal("7099.975", wallet.usdBalance)
                    assertDecimal("0.05", wallet.btcBalance)
                    val ledger = TradingRepository(reopened).observeTrades().first()
                    assertEquals(listOf(TradeSide.SELL, TradeSide.BUY), ledger.map { it.side })
                    assertEquals(price, ledger.last().executionPrice)
                    assertDecimal("6000.025", ledger.last().totalUsd)
                    val quote = checkNotNull(reopened.marketPriceDao().get()).toDomain()
                    assertDecimal("62000", quote.price)
                    assertEquals(2L, quote.tradeId)
                } finally {
                    reopened.close()
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test
    fun concurrentOrdersCannotOverspend() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, PaperTradeDatabase::class.java).build()
        try {
            withTimeout(15_000) {
                val repository = TradingRepository(db)
                val results = coroutineScope {
                    List(2) { async { repository.execute(TradeSide.BUY, "0.1", MarketTick(price, 1000L, 1L), 1000L) } }.awaitAll()
                }
                assertEquals(1, results.count { it is TradeResult.Filled })
                assertEquals(1, results.count { it is TradeResult.Rejected })
                val wallet = checkNotNull(db.walletDao().getWallet()).toDomain()
                assertDecimal("3999.975", wallet.usdBalance)
                assertDecimal("0.1", wallet.btcBalance)
                assertEquals(1, repository.observeTrades().first().size)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun rejectedOrderDoesNotChangeExistingWalletOrLedger() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, PaperTradeDatabase::class.java).build()
        try {
            withTimeout(15_000) {
                db.walletDao().insertIfMissing(WalletEntity())
                val before = db.walletDao().getWallet()
                val repository = TradingRepository(db)
                assertTrue(repository.execute(TradeSide.SELL, "0.1", MarketTick(price, 1000L, 1L), 1000L) is TradeResult.Rejected)
                assertEquals(before, db.walletDao().getWallet())
                assertTrue(repository.observeTrades().first().isEmpty())
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun failedLedgerInsertRollsBackWalletUpdate() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, PaperTradeDatabase::class.java).build()
        try {
            withTimeout(15_000) {
                db.walletDao().insertIfMissing(WalletEntity())
                val before = db.walletDao().getWallet()
                // Force a real SQLite insert failure after the repository updates the wallet.
                withContext(Dispatchers.IO) {
                    db.openHelper.writableDatabase.execSQL(
                        "CREATE TRIGGER reject_trade BEFORE INSERT ON trades BEGIN SELECT RAISE(ABORT, 'forced ledger failure'); END"
                    )
                }
                val repository = TradingRepository(db)
                val failure = runCatching { repository.execute(TradeSide.BUY, "0.01", MarketTick(price, 1000L, 1L), 1000L) }.exceptionOrNull()
                assertNotNull(failure)
                assertTrue(failure.toString().contains("forced ledger failure"))
                assertEquals(before, db.walletDao().getWallet())
                assertTrue(repository.observeTrades().first().isEmpty())
                assertEquals(null, db.marketPriceDao().get())
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun failedQuoteWriteRollsBackWalletAndLedger() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, PaperTradeDatabase::class.java).build()
        try {
            withTimeout(15_000) {
                db.walletDao().insertIfMissing(WalletEntity())
                val before = db.walletDao().getWallet()
                withContext(Dispatchers.IO) {
                    db.openHelper.writableDatabase.execSQL(
                        "CREATE TRIGGER reject_quote BEFORE INSERT ON market_price BEGIN SELECT RAISE(ABORT, 'forced quote failure'); END"
                    )
                }
                val repo = TradingRepository(db)
                val failure = runCatching { repo.execute(TradeSide.BUY, "0.01", MarketTick(price, 1000L, 1L), 1000L) }.exceptionOrNull()
                assertNotNull(failure)
                assertEquals(before, db.walletDao().getWallet())
                assertTrue(repo.observeTrades().first().isEmpty())
                assertEquals(null, db.marketPriceDao().get())
            }
        } finally { db.close() }
    }

    private fun assertDecimal(expected: String, actual: BigDecimal) {
        assertEquals(0, BigDecimal(expected).compareTo(actual))
    }
}
