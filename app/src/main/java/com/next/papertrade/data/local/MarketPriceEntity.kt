package com.next.papertrade.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.next.papertrade.domain.model.MarketTick
import java.math.BigDecimal

/** A single last-known quote, never a source of executable prices after restart. */
@Entity(tableName = "market_price")
data class MarketPriceEntity(
    @PrimaryKey val id: Int = 1,
    val price: String,
    val tradeTimeMillis: Long,
    val tradeId: Long
) {
    fun toDomain() = MarketTick(BigDecimal(price), tradeTimeMillis, tradeId)

    companion object {
        fun from(tick: MarketTick) = MarketPriceEntity(
            price = tick.price.toPlainString(), tradeTimeMillis = tick.tradeTimeMillis, tradeId = tick.tradeId
        )
    }
}
