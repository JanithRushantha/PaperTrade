package com.next.papertrade.data.remote

import com.next.papertrade.domain.model.Candle
import com.next.papertrade.domain.model.CandleUpdate
import com.next.papertrade.domain.model.MarketTick
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.math.BigDecimal

/** Binance returns klines as positional arrays and trade events as objects. */
internal object BinanceMarketParser {
    const val MAX_REST_BYTES = 256L * 1024L
    private const val MAX_EVENT_CHARS = 8_192
    private const val MAX_HISTORY_ROWS = 100
    private val plainPrice = Regex("[0-9]{1,12}(?:\\.[0-9]{1,8})?")

    // Market prices are plain decimal strings. Reject exponent notation and oversized
    // values before BigDecimal construction or later toPlainString / chart conversion.
    private fun price(raw: String): BigDecimal {
        require(raw.length <= 21 && plainPrice.matches(raw)) { "Invalid market price format" }
        return raw.toBigDecimal().also { require(it.signum() > 0) }
    }

    private fun validateMinute(start: Long, end: Long) {
        // A one-minute candle opens at a minute boundary and closes one ms before the next.
        require(start in 0L..4_102_444_800_000L &&
            start % 60_000L == 0L && end == start + 59_999L) { "Invalid kline interval" }
    }

    fun candles(payload: String): List<Candle> {
        require(payload.length.toLong() <= MAX_REST_BYTES) { "Market history too large" }
        val rows = Json.parseToJsonElement(payload).jsonArray
        require(rows.size <= MAX_HISTORY_ROWS) { "Too many market candles" }
        return rows.map { element ->
            val row = element.jsonArray
            require(row.size >= 7) { "Incomplete kline" }
            val start = row[0].jsonPrimitive.long
            val end = row[6].jsonPrimitive.long
            validateMinute(start, end)
            Candle(
                openTimeMillis = start,
                open = price(row[1].jsonPrimitive.content),
                high = price(row[2].jsonPrimitive.content),
                low = price(row[3].jsonPrimitive.content),
                close = price(row[4].jsonPrimitive.content),
                closeTimeMillis = end
            )
        }.distinctBy(Candle::openTimeMillis).sortedBy(Candle::openTimeMillis)
    }

    fun candleUpdate(payload: String): CandleUpdate {
        require(payload.length <= MAX_EVENT_CHARS) { "Market event too large" }
        val event = Json.parseToJsonElement(payload).jsonObject
        require(event.getValue("e").jsonPrimitive.content == "kline")
        require(event.getValue("s").jsonPrimitive.content == "BTCUSDT")
        val kline = event.getValue("k").jsonObject
        require(kline.getValue("s").jsonPrimitive.content == "BTCUSDT")
        require(kline.getValue("i").jsonPrimitive.content == "1m")
        val start = kline.getValue("t").jsonPrimitive.long
        val end = kline.getValue("T").jsonPrimitive.long
        validateMinute(start, end)
        val eventTime = event.getValue("E").jsonPrimitive.long
        // Live updates must describe the active/recent minute, not an unrelated timestamp.
        require(eventTime >= start && eventTime - start <= 120_000L) { "Inconsistent kline timestamp" }
        return CandleUpdate(
            candle = Candle(
                openTimeMillis = start,
                open = price(kline.getValue("o").jsonPrimitive.content),
                high = price(kline.getValue("h").jsonPrimitive.content),
                low = price(kline.getValue("l").jsonPrimitive.content),
                close = price(kline.getValue("c").jsonPrimitive.content),
                closeTimeMillis = end
            ),
            eventTimeMillis = eventTime,
            isClosed = kline.getValue("x").jsonPrimitive.boolean
        )
    }

    fun trade(payload: String): MarketTick {
        require(payload.length <= MAX_EVENT_CHARS) { "Market event too large" }
        val event = Json.parseToJsonElement(payload).jsonObject
        require(event.getValue("e").jsonPrimitive.content == "trade")
        require(event.getValue("s").jsonPrimitive.content == "BTCUSDT")
        return MarketTick(
            price = price(event.getValue("p").jsonPrimitive.content),
            tradeTimeMillis = event.getValue("T").jsonPrimitive.long,
            tradeId = event.getValue("t").jsonPrimitive.long
        )
    }
}
