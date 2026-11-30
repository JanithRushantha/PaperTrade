package com.next.papertrade.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.next.papertrade.domain.model.Wallet
import java.math.BigDecimal

/** Decimal strings preserve exact monetary values in SQLite. One wallet row per app. */
@Entity(tableName = "wallet")
data class WalletEntity(
    @PrimaryKey val id: Int = SINGLE_WALLET_ID,
    val usdBalance: String = "10000.00",
    val btcBalance: String = "0.00000000"
) {
    fun toDomain(): Wallet = Wallet(BigDecimal(usdBalance), BigDecimal(btcBalance))

    companion object {
        const val SINGLE_WALLET_ID = 1
    }
}
