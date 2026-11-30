package com.next.papertrade.ui.trading

import com.next.papertrade.domain.model.Candle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class ChartGeometryTest {
    private fun candle(minute: Long, low: String = "90", high: String = "110") = Candle(
        minute * 60_000, BigDecimal("100"), BigDecimal(high), BigDecimal(low),
        BigDecimal("100"), (minute + 1) * 60_000 - 1
    )

    @Test fun `empty chart has no geometry`() {
        assertNull(ChartGeometry.from(emptyList(), 30))
    }

    @Test fun `flat candle receives a nonzero vertical scale`() {
        val geometry = ChartGeometry.from(listOf(candle(30, "100", "100")), 30)!!
        assertTrue(geometry.maxPrice > geometry.minPrice)
        assertTrue(geometry.yFraction(100.0).isFinite())
        assertEquals(0.5f, geometry.yFraction(100.0), 0.0001f)
    }

    @Test fun `visible time window scales only visible candles`() {
        val geometry = ChartGeometry.from(listOf(candle(1, "1", "5000"), candle(30), candle(31)), 2)!!
        assertEquals(2, geometry.candles.size)
        assertTrue(geometry.maxPrice < 200)
        assertTrue(geometry.minPrice > 50)
        assertTrue(geometry.yFraction(110.0) < geometry.yFraction(90.0))
    }

    @Test fun `gap retains its actual time slot and cannot be selected`() {
        val geometry = ChartGeometry.from(listOf(candle(28), candle(30)), 3)!!
        assertEquals(0, geometry.slot(28 * 60_000L))
        assertEquals(2, geometry.slot(30 * 60_000L))
        assertEquals(candle(28), geometry.candleAt(0f))
        assertNull(geometry.candleAt(0.5f))
        assertEquals(candle(30), geometry.candleAt(1f))
    }

    @Test fun `one live candle with sparse history stays at right edge`() {
        val geometry = ChartGeometry.from(listOf(candle(100)), 30)!!
        assertNotNull(geometry.candleAt(0.99f))
        assertNull(geometry.candleAt(0.01f))
        assertNull(geometry.candleAt(-0.1f))
        assertNull(geometry.candleAt(Float.NaN))
    }
}
