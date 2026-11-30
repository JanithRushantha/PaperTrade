package com.next.papertrade.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Ledger schema for the upcoming local order engine. No trade is written by the market feed. */
@Entity(tableName = "trades", indices = [Index(value = ["executedAtMillis"])])
data class TradeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val side: String,
    val quantityBtc: String,
    val executionPrice: String,
    val totalUsd: String,
    val executedAtMillis: Long
)
