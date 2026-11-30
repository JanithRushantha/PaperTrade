package com.next.papertrade.data.repository

import com.next.papertrade.data.local.WalletDao
import com.next.papertrade.data.local.WalletEntity
import com.next.papertrade.domain.model.Wallet
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

class WalletRepository(private val dao: WalletDao) {
    /** Idempotent initialization, followed by Room's observable query. */
    fun observeWallet(): Flow<Wallet> = flow {
        dao.insertIfMissing(WalletEntity())
        emitAll(dao.observeWallet().map { entity ->
            checkNotNull(entity) { "Wallet row is missing" }.toDomain()
        })
    }
}
