package com.next.papertrade.domain

import com.next.papertrade.domain.model.Candle
import com.next.papertrade.domain.model.CandleUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class CandleSeriesTest {
    private fun candle(minute: Long, close: String = "101") = Candle(
        openTimeMillis = minute * CANDLE_INTERVAL_MILLIS,
        open = BigDecimal("100"), high = BigDecimal("110"), low = BigDecimal("90"),
        close = BigDecimal(close), closeTimeMillis = (minute + 1) * CANDLE_INTERVAL_MILLIS - 1
    )

    private fun update(minute: Long, event: Long, close: String = "101", closed: Boolean = false) =
        CandleUpdate(candle(minute, close), event, closed)

    @Test fun `updates replace the current minute without duplicating it`() {
        val series = CandleSeries(listOf(candle(1)))
        assertTrue(series.apply(update(1, 100, "102")))
        assertTrue(series.apply(update(1, 101, "103")))
        assertEquals(listOf(candle(1, "103")), series.candles)
    }

    @Test fun `new minute appends in chronological order`() {
        val series = CandleSeries(listOf(candle(1)))
        series.apply(update(2, 100))
        assertEquals(listOf(candle(1), candle(2)), series.candles)
    }

    @Test fun `late snapshots do not replace newer ones`() {
        val series = CandleSeries()
        series.apply(update(2, 200, "109"))
        assertFalse(series.apply(update(2, 199, "101")))
        assertEquals(candle(2, "109"), series.candles.single())
    }

    @Test fun `a closed candle cannot become partial again`() {
        val series = CandleSeries()
        series.apply(update(2, 200, "108", closed = true))
        assertFalse(series.apply(update(2, 201, "101")))
        assertEquals(candle(2, "108"), series.candles.single())
    }

    @Test fun `rest history does not discard live updates received during loading`() {
        val series = CandleSeries()
        series.apply(update(3, 200, "109"))
        series.replaceHistory(listOf(candle(1), candle(2), candle(3)))
        assertEquals(listOf(candle(1), candle(2), candle(3, "109")), series.candles)
    }

    @Test fun `rest fills completed minutes instead of keeping earlier partial snapshots`() {
        val series = CandleSeries()
        series.apply(update(2, 100, "102"))
        series.replaceHistory(listOf(candle(2, "108"), candle(3)))
        assertFalse(series.apply(update(2, 101, "103")))
        assertEquals(candle(2, "108"), series.candles.first())
    }

    @Test fun `reconnect backfills gaps and discards stale cached values`() {
        val series = CandleSeries(listOf(candle(1), candle(2, "102")))
        series.apply(update(2, 100, "103"))
        series.beginAttempt()
        series.apply(update(4, 400, "109"))
        series.replaceHistory(listOf(candle(2, "108"), candle(3), candle(4)))
        assertEquals(listOf(candle(2, "108"), candle(3), candle(4, "109")), series.candles)
    }

    @Test fun `rolling window retains at most one hundred minutes`() {
        val series = CandleSeries((1L..100L).map { candle(it) })
        series.apply(update(101, 1000))
        assertEquals(100, series.candles.size)
        assertEquals(candle(2), series.candles.first())
        assertFalse(series.apply(update(1, 1001)))
    }

    @Test fun `missing minutes are not fabricated`() {
        val series = CandleSeries(listOf(candle(1)))
        series.apply(update(4, 400))
        assertEquals(listOf(candle(1), candle(4)), series.candles)
    }
}
