package com.next.papertrade.domain

import com.next.papertrade.domain.model.Candle
import com.next.papertrade.domain.model.CandleUpdate

internal const val CANDLE_INTERVAL_MILLIS = 60_000L
internal const val MAX_CANDLES = 100

/**
 * A bounded one-minute series. Owned by the chart coroutine on the main dispatcher.
 * Live metadata survives socket reconnects within a visible session so an in-flight
 * REST response cannot overwrite accepted live updates. No synthetic candles are created for gaps.
 */
internal class CandleSeries(initial: List<Candle> = emptyList()) {
    private var current = bounded(initial)
    private val live = mutableMapOf<Long, CandleUpdate>()
    private var restFinalBefore: Long? = null
    val candles: List<Candle> get() = current

    fun beginAttempt() {
        live.clear()
        restFinalBefore = null
    }

    /** True if this snapshot is not an older/partial replacement of a final candle. */
    fun apply(update: CandleUpdate): Boolean {
        val key = update.candle.openTimeMillis
        if (!update.isClosed && restFinalBefore?.let { key < it } == true) return false
        val previous = live[key]
        if (previous != null && (
                update.eventTimeMillis < previous.eventTimeMillis ||
                    (previous.isClosed && !update.isClosed)
            )) return false
        // An event outside the retained window cannot be used to mark the chart fresh.
        val latest = current.lastOrNull()?.openTimeMillis
        if (latest != null && key < latest - (MAX_CANDLES - 1L) * CANDLE_INTERVAL_MILLIS) return false
        live[key] = update
        current = bounded(current.filterNot { it.openTimeMillis == key } + update.candle)
        prune()
        return true
    }

    /** REST backfills missed minutes; live snapshots that arrived meanwhile are not discarded. */
    fun replaceHistory(history: List<Candle>) {
        if (history.isEmpty()) return
        val byTime = history.associateBy { it.openTimeMillis }.toMutableMap()
        val lastRestTime = history.maxOf { it.openTimeMillis }
        restFinalBefore = lastRestTime
        for ((time, update) in live) {
            // If REST already contains the next minute, prefer its completed candle
            // over an earlier non-final websocket snapshot for that same minute.
            if (update.isClosed || time >= lastRestTime || time !in byTime) {
                byTime[time] = update.candle
            }
        }
        // Late non-final events must not replace REST's already completed candles.
        live.entries.removeAll { (time, update) ->
            time < lastRestTime && time in byTime && !update.isClosed
        }
        current = bounded(byTime.values.toList())
        prune()
    }

    private fun prune() {
        val retained = current.mapTo(mutableSetOf()) { it.openTimeMillis }
        live.keys.retainAll(retained)
    }

    private fun bounded(values: List<Candle>): List<Candle> {
        val sorted = values.distinctBy(Candle::openTimeMillis).sortedBy(Candle::openTimeMillis)
        val latest = sorted.lastOrNull()?.openTimeMillis ?: return emptyList()
        return sorted.filter { it.openTimeMillis >= latest - (MAX_CANDLES - 1L) * CANDLE_INTERVAL_MILLIS }
            .takeLast(MAX_CANDLES)
    }
}
