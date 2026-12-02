package com.next.papertrade.ui.trading

import android.graphics.Paint
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.next.papertrade.domain.model.Candle
import com.next.papertrade.ui.theme.Amber
import com.next.papertrade.ui.theme.Loss
import com.next.papertrade.ui.theme.Mint
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.sample

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
private val detailTimeFormat = DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.US)

@Composable
internal fun MarketChartCard(
    candles: List<Candle>,
    connection: ConnectionState,
    loadingHistory: Boolean,
    historyError: String?,
    price: BigDecimal?,
    priceSource: String,
    priceLive: Boolean
) {
    var minutes by rememberSaveable { mutableStateOf(30) }
    var selectedTime by rememberSaveable { mutableStateOf<Long?>(null) }
    var detailsExpanded by rememberSaveable { mutableStateOf(false) }
    val geometry = remember(candles, minutes) { ChartGeometry.from(candles, minutes) }
    val visible = geometry?.candles.orEmpty()
    val selected = visible.firstOrNull { it.openTimeMillis == selectedTime }
    val latest = visible.lastOrNull()
    val detail = selected ?: latest
    val zone = ZoneId.systemDefault()
    val live = connection == ConnectionState.LIVE
    val status = when (connection) {
        ConnectionState.LIVE -> "Live candles"
        ConnectionState.CONNECTING -> "Connecting chart"
        ConnectionState.RECONNECTING -> "Chart reconnecting"
        ConnectionState.STALE -> "Chart data stale"
        ConnectionState.PAUSED -> "Chart paused"
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AssetHeading("₿", "Bitcoin", "BTC / USD", Amber)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            LivePriceHeadline(price, priceLive)
            Text(priceSource, style = MaterialTheme.typography.bodySmall,
                color = if (priceLive) Mint else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Price chart · 1m", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(status, style = MaterialTheme.typography.labelSmall,
                color = if (live) Mint else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(30, 60, 100).forEach { window ->
                FilterChip(selected = minutes == window, onClick = {
                    minutes = window
                    selectedTime = null
                }, label = { Text("${window}m") })
            }
        }
        if (loadingHistory) LinearProgressIndicator(Modifier.fillMaxWidth())
        historyError?.let {
            Text(it, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }
        if (geometry == null || detail == null) {
            Box(Modifier.fillMaxWidth().height(218.dp).background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center) {
                Text(if (loadingHistory) "Loading market history…" else "Waiting for market candles.",
                    modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            ChartPlot(geometry, selected?.openTimeMillis, live, zone) { selectedTime = it }
            val detailIndex = visible.indexOfFirst { it.openTimeMillis == detail.openTimeMillis }
            TradingPanel(padding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(if (selected != null) "Selected candle" else "Latest candle", style = MaterialTheme.typography.labelMedium)
                        Text("${detailTimeFormat.withZone(zone).format(Instant.ofEpochMilli(detail.openTimeMillis))} · ${usd(detail.close)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { detailsExpanded = !detailsExpanded }, modifier = Modifier.testTag("candle-details")) {
                        Text(if (detailsExpanded) "Hide OHLC" else "OHLC")
                    }
                }
                if (detailsExpanded) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OhlcValue("Open", detail.open)
                            OhlcValue("Low", detail.low)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OhlcValue("High", detail.high)
                            OhlcValue("Close", detail.close)
                        }
                    }
                    // Accessible alternatives to gestures remain available when details are expanded.
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(enabled = detailIndex > 0, onClick = {
                            selectedTime = visible.getOrNull(detailIndex - 1)?.openTimeMillis
                        }) { Text("Previous") }
                        TextButton(enabled = detailIndex < visible.lastIndex, onClick = {
                            selectedTime = visible.getOrNull(detailIndex + 1)?.takeUnless { it == latest }?.openTimeMillis
                        }) { Text("Next") }
                        TextButton(enabled = selected != null, onClick = { selectedTime = null }) { Text("Latest") }
                    }
                    Text("${visible.size} one-minute candles · local time. Dashed line: latest candle close.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** The displayed value is immediate; only the visual direction cue is sampled. */
@OptIn(FlowPreview::class)
@Composable
private fun LivePriceHeadline(price: BigDecimal?, live: Boolean) {
    val normal = MaterialTheme.colorScheme.onSurface
    val currentPrice by rememberUpdatedState(price)
    var direction by remember { mutableStateOf(0) }
    LaunchedEffect(live) {
        direction = 0
        if (!live) return@LaunchedEffect
        var previous = currentPrice
        snapshotFlow { currentPrice }.sample(500L).collectLatest { next ->
            val prior = previous
            previous = next
            direction = if (next != null && prior != null) next.compareTo(prior) else 0
            if (direction != 0) {
                delay(250)
                direction = 0
            }
        }
    }
    val color by animateColorAsState(if (!live) normal else when {
        direction > 0 -> Mint
        direction < 0 -> Loss
        else -> normal
    }, animationSpec = tween(180), label = "quote-tint")
    Text(price?.let(::usd) ?: "—", style = MaterialTheme.typography.headlineLarge, color = color)
}

@Composable
private fun OhlcValue(label: String, price: BigDecimal) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(NumberFormat.getCurrencyInstance(Locale.US).format(price),
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ChartPlot(
    geometry: ChartGeometry,
    selectedTime: Long?,
    live: Boolean,
    zone: ZoneId,
    onSelect: (Long?) -> Unit
) {
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    val markerColor = if (live) Mint else axisColor
    val currentGeometry by rememberUpdatedState(geometry)
    val currentSelect by rememberUpdatedState(onSelect)
    val currentSelectedTime by rememberUpdatedState(selectedTime)
    val haptics = LocalHapticFeedback.current
    val formatter = remember { NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    } }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    Canvas(
        Modifier.fillMaxWidth().height(218.dp)
            .semantics {
                contentDescription = "One-minute Bitcoin candlestick chart. Tap or drag horizontally, or expand OHLC to use Previous and Next to inspect candle prices."
            }
            .pointerInput(Unit) {
                detectTapGestures { position ->
                    val left = 4.dp.toPx()
                    val right = size.width - minOf(88.dp.toPx(), size.width * 0.35f)
                    if (right > left && position.x in left..right && position.y < size.height - 26.dp.toPx()) {
                        val time = currentGeometry.candleAt((position.x - left) / (right - left))?.openTimeMillis
                        if (time != null && time != currentSelectedTime) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        currentSelect(time)
                    }
                }
            }
            .pointerInput(Unit) {
                fun selectAt(x: Float) {
                    val left = 4.dp.toPx()
                    val right = size.width - minOf(88.dp.toPx(), size.width * 0.35f)
                    if (right > left && x in left..right) {
                        currentSelect(currentGeometry.candleAt((x - left) / (right - left))?.openTimeMillis)
                    }
                }
                detectHorizontalDragGestures(
                    onDragStart = { selectAt(it.x) },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        selectAt(change.position.x)
                    }
                )
            }
    ) {
        val left = 4.dp.toPx()
        val right = size.width - minOf(88.dp.toPx(), size.width * 0.35f)
        val top = 12.dp.toPx()
        val bottom = size.height - 26.dp.toPx()
        if (right <= left || bottom <= top) return@Canvas
        val width = right - left
        val height = bottom - top
        fun x(time: Long) = left + geometry.xFraction(time) * width
        fun y(price: Double) = top + geometry.yFraction(price) * height
        val canvas = drawContext.canvas.nativeCanvas
        paint.textSize = minOf(10.sp.toPx(), 13.dp.toPx())
        paint.color = axisColor.toArgb()
        paint.textAlign = Paint.Align.LEFT
        val marker = geometry.candles.last().close.toDouble()
        val markerY = y(marker)
        for (i in 0..4) {
            val fraction = i / 4.0
            val gridY = top + fraction.toFloat() * height
            drawLine(gridColor, Offset(left, gridY), Offset(right, gridY), strokeWidth = 1.dp.toPx())
            if (kotlin.math.abs(gridY - markerY) > 15.dp.toPx()) {
                canvas.drawText(formatter.format(geometry.priceAt(fraction)), right + 5.dp.toPx(),
                    gridY - (paint.ascent() + paint.descent()) / 2f, paint)
            }
        }
        val slotWidth = width / geometry.slotCount
        val bodyWidth = (slotWidth * 0.62f).coerceAtLeast(1f).coerceAtMost(slotWidth)
        for (candle in geometry.candles) {
            val color = if (candle.close >= candle.open) Mint else Loss
            val cx = x(candle.openTimeMillis)
            drawLine(color, Offset(cx, y(candle.high.toDouble())), Offset(cx, y(candle.low.toDouble())),
                strokeWidth = minOf(1.dp.toPx(), bodyWidth))
            val openY = y(candle.open.toDouble())
            val closeY = y(candle.close.toDouble())
            drawRect(color, Offset(cx - bodyWidth / 2, minOf(openY, closeY)),
                Size(bodyWidth, kotlin.math.abs(openY - closeY).coerceAtLeast(1.dp.toPx())))
        }
        val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
        drawLine(markerColor, Offset(left, markerY), Offset(right, markerY),
            strokeWidth = 1.dp.toPx(), pathEffect = dash)
        // Current candle close label; the separate price card remains the exact trade feed.
        val tagHeight = 19.dp.toPx()
        val tagWidth = size.width - right - 2.dp.toPx()
        if (tagWidth > 0f) {
            drawRoundRect(markerColor, Offset(right + 2.dp.toPx(), markerY - tagHeight / 2),
                Size(tagWidth, tagHeight), CornerRadius(4.dp.toPx()))
            paint.color = Color(0xFF0B1119).toArgb()
            paint.textAlign = Paint.Align.CENTER
            canvas.drawText(formatter.format(marker), right + 2.dp.toPx() + tagWidth / 2,
                markerY - (paint.ascent() + paint.descent()) / 2f, paint)
        }
        selectedTime?.let { time ->
            val candle = geometry.candles.firstOrNull { it.openTimeMillis == time }
            if (candle != null) {
                val cx = x(time)
                val cy = y(candle.close.toDouble())
                drawLine(axisColor, Offset(cx, top), Offset(cx, bottom),
                    strokeWidth = 1.dp.toPx(), pathEffect = dash)
                drawCircle(axisColor, 3.dp.toPx(), Offset(cx, cy))
            }
        }
        paint.color = axisColor.toArgb()
        paint.textAlign = Paint.Align.CENTER
        val labelSlots = if (width > 180.dp.toPx()) listOf(0, geometry.slotCount / 2, geometry.slotCount - 1)
            else listOf(0, geometry.slotCount - 1)
        for (slot in labelSlots.distinct()) {
            val time = geometry.timeAt(slot)
            val label = timeFormat.withZone(zone).format(Instant.ofEpochMilli(time))
            val half = paint.measureText(label) / 2
            val labelX = if (width > 2 * half) x(time).coerceIn(left + half, right - half) else (left + right) / 2
            canvas.drawText(label, labelX, bottom + 18.dp.toPx(), paint)
        }
    }
}
