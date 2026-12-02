package com.next.papertrade.data.repository

import com.next.papertrade.data.remote.BinanceMarketParser
import com.next.papertrade.data.remote.MarketRequestGate
import com.next.papertrade.domain.model.Candle
import com.next.papertrade.domain.model.CandleUpdate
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
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

/** Read-only public market data. No authenticated or order endpoints. */
internal class MarketRepository(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build(),
    private val candlesUrl: String = CANDLES_URL,
    private val tradesUrl: String = TRADES_URL,
    private val klinesUrl: String = KLINES_URL,
    private val requestGate: MarketRequestGate = MarketRequestGate(),
    private val wallNowMillis: () -> Long = System::currentTimeMillis
) {
    fun rateLimitRemainingMillis(): Long = requestGate.remainingMillis()
    suspend fun awaitMarketAccess() = requestGate.awaitReady()

    suspend fun loadCandles(): List<Candle> {
        awaitMarketAccess()
        return requestCandles()
    }

    private suspend fun requestCandles(): List<Candle> = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(Request.Builder().url(candlesUrl).build())
        // Bound the whole REST call, even when a server slowly drips bytes.
        call.timeout().timeout(20, TimeUnit.SECONDS)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    response.use {
                        if (!it.isSuccessful) throw requestGate.recordResponse(it.code, it.header("Retry-After"))
                        val source = it.body?.source() ?: throw IOException("Empty market response")
                        // Bound the decompressed response before allocating a String.
                        if (source.request(BinanceMarketParser.MAX_REST_BYTES + 1L)) {
                            throw IOException("Market history response too large")
                        }
                        val body = source.readUtf8()
                        BinanceMarketParser.candles(body).also { candles ->
                            if (candles.isEmpty()) throw IOException("No market candles")
                            // Prefer the HTTP server's time when supplied, so a bad local clock
                            // does not create a far-future chart. Never require a network time API.
                            val responseTime = it.header("Date")?.let { header ->
                                runCatching { ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull()
                            } ?: wallNowMillis()
                            val newest = candles.last().openTimeMillis
                            if (newest > responseTime && newest - responseTime > 120_000L) {
                                throw IOException("Market history contains future candles")
                            }
                        }
                    }
                }
                continuation.resumeWith(result)
            }
        })
    }

    /** Trade ticks may be conflated: only the latest price is needed for the UI/order. */
    fun observeTrades(): Flow<MarketTick> =
        observeSocket(tradesUrl, BinanceMarketParser::trade).buffer(Channel.CONFLATED)

    /** Keep kline events in order, including the final update at a minute boundary. */
    internal fun observeCandles(): Flow<CandleUpdate> =
        observeSocket(klinesUrl, BinanceMarketParser::candleUpdate).buffer(Channel.BUFFERED)

    /** Cold flow: collecting opens a socket; cancellation closes it. */
    private fun <T> observeSocket(url: String, parse: (String) -> T): Flow<T> = callbackFlow {
        awaitMarketAccess()
        val socket = client.newWebSocket(
            Request.Builder().url(url).build(),
            object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    val event = runCatching { parse(text) }.getOrNull() ?: return
                    // Recover rather than silently losing a kline if the channel is full.
                    val sent = trySend(event)
                    if (sent.isFailure && !sent.isClosed) {
                        close(IOException("Market stream buffer full"))
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, reason)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    close(IOException("Market stream closed ($code)"))
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    val failure = if (response != null && !response.isSuccessful) {
                        requestGate.recordResponse(response.code, response.header("Retry-After"))
                    } else t
                    response?.body?.close()
                    close(failure)
                }
            }
        )
        awaitClose { socket.cancel() }
    }

    private companion object {
        const val CANDLES_URL = "https://data-api.binance.vision/api/v3/klines?symbol=BTCUSDT&interval=1m&limit=100"
        const val TRADES_URL = "wss://data-stream.binance.vision:443/ws/btcusdt@trade"
        const val KLINES_URL = "wss://data-stream.binance.vision:443/ws/btcusdt@kline_1m"
    }
}
