package com.next.papertrade.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TradeDao {
    @Insert
    suspend fun insertTrade(trade: TradeEntity): Long

    // Stable ordering even when two trades share a timestamp.
    @Query("SELECT * FROM trades ORDER BY executedAtMillis DESC, id DESC")
    fun observeTrades(): Flow<List<TradeEntity>>
}
