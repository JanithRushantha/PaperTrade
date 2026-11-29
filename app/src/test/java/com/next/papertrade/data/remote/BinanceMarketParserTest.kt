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
}
