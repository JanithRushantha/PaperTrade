package com.next.papertrade.data.remote

import com.next.papertrade.domain.model.Candle
import com.next.papertrade.domain.model.MarketTick
import kotlinx.serialization.json.Json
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
