package com.next.papertrade.ui.trading

import com.next.papertrade.domain.CANDLE_INTERVAL_MILLIS
import com.next.papertrade.domain.model.Candle
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max

/** Floating point is used ONLY for pixels/axis positions, never for order arithmetic. */
internal data class ChartGeometry private constructor(
    val candles: List<Candle>,
    val firstTime: Long,
    val slotCount: Int,
    val minPrice: Double,
    val maxPrice: Double
) {
    fun slot(time: Long): Int = ((time - firstTime) / CANDLE_INTERVAL_MILLIS).toInt()
    fun timeAt(slot: Int): Long = firstTime + slot * CANDLE_INTERVAL_MILLIS
    fun xFraction(time: Long): Float = (slot(time) + 0.5f) / slotCount
    fun yFraction(price: Double): Float = ((maxPrice - price) / (maxPrice - minPrice)).toFloat()
    fun priceAt(fraction: Double): Double = maxPrice - fraction * (maxPrice - minPrice)

    /** Do not select a fabricated candle when the chosen minute is missing. */
    fun candleAt(fraction: Float): Candle? {
        if (!fraction.isFinite() || fraction !in 0f..1f) return null
        val index = floor(fraction * slotCount).toInt().coerceIn(0, slotCount - 1)
        return candles.firstOrNull { it.openTimeMillis == timeAt(index) }
    }

    companion object {
        fun from(values: List<Candle>, minutes: Int): ChartGeometry? {
            require(minutes in 1..100)
            val last = values.maxOfOrNull { it.openTimeMillis } ?: return null
            val first = (last - (minutes - 1L) * CANDLE_INTERVAL_MILLIS).coerceAtLeast(0L)
            val visible = values.filter { it.openTimeMillis in first..last }.sortedBy(Candle::openTimeMillis)
            val low = visible.minOf { it.low.toDouble() }
            val high = visible.maxOf { it.high.toDouble() }
            if (!low.isFinite() || !high.isFinite() || low <= 0.0 || high < low) return null
            val padding = max((high - low) * 0.08, max(abs(high) * 0.00005, 0.01))
            val min = (low - padding).coerceAtLeast(0.0)
            val max = high + padding
            if (!max.isFinite() || max <= min) return null
            val slots = ((last - first) / CANDLE_INTERVAL_MILLIS).toInt() + 1
            return ChartGeometry(visible, first, slots, min, max)
        }
    }
}
