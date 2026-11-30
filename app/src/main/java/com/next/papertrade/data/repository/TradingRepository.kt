package com.next.papertrade.data.repository

import androidx.room.withTransaction
import com.next.papertrade.data.local.PaperTradeDatabase
import com.next.papertrade.data.local.TradeEntity
import com.next.papertrade.data.local.WalletEntity
import com.next.papertrade.data.local.saveIfNewer
import com.next.papertrade.domain.model.MarketTick
import com.next.papertrade.domain.TradingEngine
import com.next.papertrade.domain.model.Trade
import com.next.papertrade.domain.model.TradeResult
import com.next.papertrade.domain.model.TradeSide
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.math.BigDecimal

/** Local orders only. The caller supplies an immutable snapshot of the live market price. */
class TradingRepository(private val database: PaperTradeDatabase) {
    private val walletDao = database.walletDao()
    private val tradeDao = database.tradeDao()

    fun observeTrades(): Flow<List<Trade>> = tradeDao.observeTrades().map { rows ->
        rows.map { it.toDomain() }
    }

    suspend fun execute(
        side: TradeSide,
        quantityText: String,
        tick: MarketTick,
        executedAtMillis: Long
    ): TradeResult = database.withTransaction {
        walletDao.insertIfMissing(WalletEntity())
        // Always read the latest committed wallet inside the transaction, never a UI snapshot.
        val current = checkNotNull(walletDao.getWallet()) { "Wallet row is missing" }
        when (val result = TradingEngine.execute(current.toDomain(), side, quantityText, tick.price, executedAtMillis)) {
            is TradeResult.Rejected -> result
            is TradeResult.Filled -> {
                check(walletDao.updateWallet(current.copy(
                    usdBalance = result.wallet.usdBalance.toPlainString(),
                    btcBalance = result.wallet.btcBalance.toPlainString()
                )) == 1) { "Wallet update failed" }
                val trade = result.trade
                val id = tradeDao.insertTrade(TradeEntity(
                    side = trade.side.name,
                    quantityBtc = trade.quantityBtc.toPlainString(),
                    executionPrice = trade.executionPrice.toPlainString(),
                    totalUsd = trade.totalUsd.toPlainString(),
                    executedAtMillis = trade.executedAtMillis
                ))
                check(id > 0) { "Trade insert failed" }
                // Persist the order's quote in the same commit, even if the process dies
                // before the background quote-cache writer runs. A newer quote wins.
                database.marketPriceDao().saveIfNewer(tick)
                // Any thrown exception rolls back both the wallet update and the ledger insert.
                result.copy(trade = trade.copy(id = id))
            }
        }
    }
}

private fun TradeEntity.toDomain() = Trade(
    id = id,
    side = TradeSide.valueOf(side),
    quantityBtc = BigDecimal(quantityBtc),
    executionPrice = BigDecimal(executionPrice),
    totalUsd = BigDecimal(totalUsd),
    executedAtMillis = executedAtMillis
)
