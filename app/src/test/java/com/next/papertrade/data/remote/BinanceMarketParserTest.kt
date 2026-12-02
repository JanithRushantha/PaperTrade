package com.next.papertrade.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal

class BinanceMarketParserTest {
    @Test
    fun `historical prices retain decimal precision and chronological order`() {
        val candles = BinanceMarketParser.candles("""
            [[1795971600000,"60114.95000000","60166.66000000","60114.95000000","60145.11000000","11.67109000",1795971659999],
             [1795971540000,"60104.58000000","60116.15000000","60104.57000000","60114.94000000","4.24816000",1795971599999]]
        """.trimIndent())
        assertEquals(2, candles.size)
        assertEquals(1795971540000L, candles.first().openTimeMillis)
        assertEquals(BigDecimal("60114.94000000"), candles.first().close)
        assertEquals(BigDecimal("60166.66000000"), candles.last().high)
    }

    @Test
    fun `trade event preserves the exact price and exchange timestamp`() {
        val tick = BinanceMarketParser.trade("""
            {"e":"trade","s":"BTCUSDT","p":"60139.96000000","T":1795971660123,"t":12345}
        """.trimIndent())
        assertEquals(BigDecimal("60139.96000000"), tick.price)
        assertEquals(1795971660123L, tick.tradeTimeMillis)
        assertEquals(12345L, tick.tradeId)
    }

    @Test
    fun `nonpositive trade prices are rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            BinanceMarketParser.trade("""{"e":"trade","s":"BTCUSDT","p":"0","T":1795971660123,"t":12345}""")
        }
    }

    @Test
    fun `events from a different symbol are rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            BinanceMarketParser.trade("""{"e":"trade","s":"ETHUSDT","p":"60139.96","T":1795971660123,"t":12345}""")
        }
    }

    @Test
    fun `invalid candle ranges are rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            BinanceMarketParser.candles("""[[1795971540000,"20","10","5","8","1",1795971599999]]""")
        }
    }
    @Test
    fun `live kline maps exact OHLC and interval boundaries`() {
        val update = BinanceMarketParser.candleUpdate(KLINE)
        assertEquals(1795971660000L, update.candle.openTimeMillis)
        assertEquals(1795971719999L, update.candle.closeTimeMillis)
        assertEquals(BigDecimal("60146.01000000"), update.candle.open)
        assertEquals(BigDecimal("60155.61000000"), update.candle.high)
        assertEquals(BigDecimal("60125.44000000"), update.candle.low)
        assertEquals(BigDecimal("60139.96000000"), update.candle.close)
        assertEquals(1795971662123L, update.eventTimeMillis)
        assertEquals(false, update.isClosed)
        assertEquals(true, BinanceMarketParser.candleUpdate(KLINE.replace("false", "true")).isClosed)
    }

    @Test
    fun `kline with wrong interval or symbol is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            BinanceMarketParser.candleUpdate(KLINE.replace("1m", "5m"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BinanceMarketParser.candleUpdate(KLINE.replace("BTCUSDT", "ETHUSDT"))
        }
    }

    @Test
    fun `kline with invalid boundary is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            BinanceMarketParser.candleUpdate(KLINE.replace("1795971719999", "1795971720000"))
        }
    }

    @Test fun `oversized and scientific notation trade prices are rejected`() {
        for (invalid in listOf("1e1000000", "1e-1000000", "1234567890123", "0.000000001", "NaN", "+1")) {
            assertThrows(IllegalArgumentException::class.java) {
                BinanceMarketParser.trade("""{"e":"trade","s":"BTCUSDT","p":"$invalid","T":1795971660123,"t":12345}""")
            }
        }
    }

    @Test fun `invalid REST minute timestamps are rejected`() {
        for ((start, end) in listOf(1795971540001L to 1795971600000L,
            1795971540000L to 1795971600000L, 4_102_444_860_000L to 4_102_444_919_999L)) {
            assertThrows(IllegalArgumentException::class.java) {
                BinanceMarketParser.candles("""[[$start,"20","21","19","20","1",$end]]""")
            }
        }
    }

    @Test fun `live kline event must correspond to its candle minute`() {
        assertThrows(IllegalArgumentException::class.java) {
            BinanceMarketParser.candleUpdate(KLINE.replace("1795971662123", "1795971962123"))
        }
    }

    @Test fun `history row count and socket payload sizes are bounded`() {
        val row = """[1795971540000,"20","21","19","20","1",1795971599999]"""
        assertThrows(IllegalArgumentException::class.java) {
            BinanceMarketParser.candles(List(101) { row }.joinToString(",", "[", "]"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BinanceMarketParser.trade(" ".repeat(8193))
        }
    }

    private companion object {
        val KLINE = """{"e":"kline","E":1795971662123,"s":"BTCUSDT","k":{"t":1795971660000,"T":1795971719999,"s":"BTCUSDT","i":"1m","o":"60146.01000000","h":"60155.61000000","l":"60125.44000000","c":"60139.96000000","x":false}}"""
    }
}
