package com.next.papertrade.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.next.papertrade.data.repository.WalletRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WalletDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun initialWalletIsCreatedExactlyOnce() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, PaperTradeDatabase::class.java).build()
        try {
            withTimeout(10_000) {
                val dao = db.walletDao()
                val repository = WalletRepository(dao)
                val initial = repository.observeWallet().first()
                assertEquals(BigDecimal("10000.00"), initial.usdBalance)
                assertEquals(BigDecimal("0.00000000"), initial.btcBalance)
                assertEquals(1, dao.updateWallet(WalletEntity(usdBalance = "9000.00", btcBalance = "0.01000000")))
                // A second subscription must not reset existing holdings.
                val existing = repository.observeWallet().first()
                assertEquals(BigDecimal("9000.00"), existing.usdBalance)
                assertEquals(BigDecimal("0.01000000"), existing.btcBalance)
                assertTrue(db.tradeDao().observeTrades().first().isEmpty())
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun balancesAndLedgerSurviveDatabaseReopen() = runBlocking {
        val name = "papertrade-test-${UUID.randomUUID()}.db"
        fun openDb() = Room.databaseBuilder(context, PaperTradeDatabase::class.java, name).build()
        try {
            withTimeout(10_000) {
                val firstDb = openDb()
                try {
                    WalletRepository(firstDb.walletDao()).observeWallet().first()
                    assertEquals(1, firstDb.walletDao().updateWallet(
                        WalletEntity(usdBalance = "9000.00", btcBalance = "0.01000000")
                    ))
                    firstDb.tradeDao().insertTrade(TradeEntity(
                        side = "BUY", quantityBtc = "0.01000000", executionPrice = "100000.00",
                        totalUsd = "1000.00", executedAtMillis = 1_000L
                    ))
                } finally {
                    firstDb.close()
                }
                val reopenedDb = openDb()
                try {
                    val wallet = WalletRepository(reopenedDb.walletDao()).observeWallet().first()
                    assertEquals(BigDecimal("9000.00"), wallet.usdBalance)
                    assertEquals(BigDecimal("0.01000000"), wallet.btcBalance)
                    val trade = reopenedDb.tradeDao().observeTrades().first().single()
                    assertEquals("BUY", trade.side)
                    assertEquals("1000.00", trade.totalUsd)
                } finally {
                    reopenedDb.close()
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }
}
