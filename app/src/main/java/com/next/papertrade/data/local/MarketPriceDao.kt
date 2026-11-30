package com.next.papertrade.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.next.papertrade.domain.model.MarketTick

@Dao
interface MarketPriceDao {
    @Query("SELECT * FROM market_price WHERE id = 1")
    suspend fun get(): MarketPriceEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(entity: MarketPriceEntity): Long

    // A delayed cache write must never overwrite a newer quote (including one saved by an order).
    @Query("""UPDATE market_price SET price = :price, tradeTimeMillis = :time, tradeId = :tradeId
        WHERE id = 1 AND (tradeTimeMillis < :time OR (tradeTimeMillis = :time AND tradeId < :tradeId))""")
    suspend fun updateIfNewer(price: String, time: Long, tradeId: Long): Int
}

/** Caller must own a Room transaction; compatible with API 26 SQLite (no SQL UPSERT). */
internal suspend fun MarketPriceDao.saveIfNewer(tick: MarketTick) {
    val entity = MarketPriceEntity.from(tick)
    if (insertIfMissing(entity) == -1L) {
        updateIfNewer(entity.price, entity.tradeTimeMillis, entity.tradeId)
    }
}
