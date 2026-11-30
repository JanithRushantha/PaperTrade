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

/** Binance returns klines as positional arrays and trade events as objects. */
internal object BinanceMarketParser {
    fun candles(payload: String): List<Candle> =
        Json.parseToJsonElement(payload).jsonArray.map { element ->
            val row = element.jsonArray
            require(row.size >= 7) { "Incomplete kline" }
            Candle(
                openTimeMillis = row[0].jsonPrimitive.long,
                open = row[1].jsonPrimitive.content.toBigDecimal(),
                high = row[2].jsonPrimitive.content.toBigDecimal(),
                low = row[3].jsonPrimitive.content.toBigDecimal(),
                close = row[4].jsonPrimitive.content.toBigDecimal(),
                closeTimeMillis = row[6].jsonPrimitive.long
            )
        }.distinctBy(Candle::openTimeMillis).sortedBy(Candle::openTimeMillis)

    fun candleUpdate(payload: String): CandleUpdate {
        val event = Json.parseToJsonElement(payload).jsonObject
        require(event.getValue("e").jsonPrimitive.content == "kline")
        require(event.getValue("s").jsonPrimitive.content == "BTCUSDT")
        val kline = event.getValue("k").jsonObject
        require(kline.getValue("s").jsonPrimitive.content == "BTCUSDT")
        require(kline.getValue("i").jsonPrimitive.content == "1m")
        val start = kline.getValue("t").jsonPrimitive.long
        val end = kline.getValue("T").jsonPrimitive.long
        require(start >= 0 && start % 60_000L == 0L && end - start == 59_999L)
        return CandleUpdate(
            candle = Candle(
                openTimeMillis = start,
                open = kline.getValue("o").jsonPrimitive.content.toBigDecimal(),
                high = kline.getValue("h").jsonPrimitive.content.toBigDecimal(),
                low = kline.getValue("l").jsonPrimitive.content.toBigDecimal(),
                close = kline.getValue("c").jsonPrimitive.content.toBigDecimal(),
                closeTimeMillis = end
            ),
            eventTimeMillis = event.getValue("E").jsonPrimitive.long,
            isClosed = kline.getValue("x").jsonPrimitive.boolean
        )
    }

    fun trade(payload: String): MarketTick {
        val event = Json.parseToJsonElement(payload).jsonObject
        require(event.getValue("e").jsonPrimitive.content == "trade")
        require(event.getValue("s").jsonPrimitive.content == "BTCUSDT")
        return MarketTick(
            price = event.getValue("p").jsonPrimitive.content.toBigDecimal(),
            tradeTimeMillis = event.getValue("T").jsonPrimitive.long,
            tradeId = event.getValue("t").jsonPrimitive.long
        )
    }
}
