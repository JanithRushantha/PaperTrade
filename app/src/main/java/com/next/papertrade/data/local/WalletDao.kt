package com.next.papertrade.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WalletDao {
    // IGNORE is intentional: reopening the app must never reset an existing balance.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(wallet: WalletEntity): Long

    @Query("SELECT * FROM wallet WHERE id = 1")
    fun observeWallet(): Flow<WalletEntity?>

    @Query("SELECT * FROM wallet WHERE id = 1")
    suspend fun getWallet(): WalletEntity?

    @Update
    suspend fun updateWallet(wallet: WalletEntity): Int
}
