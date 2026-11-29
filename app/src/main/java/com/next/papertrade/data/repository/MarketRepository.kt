package com.next.papertrade.data.repository

import com.next.papertrade.data.remote.BinanceMarketParser
import com.next.papertrade.domain.model.Candle
import com.next.papertrade.domain.model.MarketTick
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

/** Read-only public market data. No authenticated or order endpoints. */
class MarketRepository(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()
) {
    suspend fun loadCandles(): List<Candle> = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(Request.Builder().url(CANDLES_URL).build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    response.use {
                        if (!it.isSuccessful) throw IOException("Market HTTP ${it.code}")
                        val body = it.body?.string() ?: throw IOException("Empty market response")
                        BinanceMarketParser.candles(body).also { candles ->
                            if (candles.isEmpty()) throw IOException("No market candles")
                        }
                    }
                }
                continuation.resumeWith(result)
            }
        })
    }

    /** Cold flow: collecting opens a socket; cancellation closes it. */
    fun observeTrades(): Flow<MarketTick> = callbackFlow {
        val socket = client.newWebSocket(
            Request.Builder().url(TRADES_URL).build(),
            object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    // A malformed individual event must not crash the whole feed.
                    val tick = runCatching { BinanceMarketParser.trade(text) }.getOrNull()
                    if (tick != null) trySend(tick)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, reason)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    close(IOException("Market stream closed ($code)"))
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    response?.close()
                    close(t)
                }
            }
        )
        awaitClose { socket.cancel() }
    }.buffer(Channel.CONFLATED)

    private companion object {
        const val CANDLES_URL = "https://data-api.binance.vision/api/v3/klines?symbol=BTCUSDT&interval=1m&limit=100"
        const val TRADES_URL = "wss://data-stream.binance.vision:443/ws/btcusdt@trade"
    }
}
