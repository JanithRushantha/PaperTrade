package com.next.papertrade.data.repository

import androidx.room.withTransaction
import com.next.papertrade.data.local.PaperTradeDatabase
import com.next.papertrade.data.local.saveIfNewer
import com.next.papertrade.domain.model.MarketTick

/** Store valuation inputs, not a second independently mutable portfolio balance. */
class MarketPriceRepository(private val database: PaperTradeDatabase) {
    suspend fun lastKnown(): MarketTick? = database.marketPriceDao().get()?.toDomain()

    suspend fun save(tick: MarketTick) = database.withTransaction {
        database.marketPriceDao().saveIfNewer(tick)
    }
}
