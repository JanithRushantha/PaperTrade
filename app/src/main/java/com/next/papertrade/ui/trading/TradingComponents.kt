package com.next.papertrade.ui.trading

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.next.papertrade.ui.theme.Amber
import com.next.papertrade.ui.theme.Loss
import com.next.papertrade.ui.theme.Mint

@Composable
internal fun TradingPanel(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(padding), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
internal fun SectionHeading(title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
internal fun MetricRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1.3f), color = valueColor, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.End)
    }
}

@Composable
internal fun ChangeLabel(metrics: PortfolioMetrics) {
    val change = metrics.netChange ?: return
    val percent = metrics.netChangePercent ?: return
    val color = when {
        change.signum() > 0 -> Mint
        change.signum() < 0 -> Loss
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text("${signedUsd(change)} (${signedPercent(percent)})", color = color, style = MaterialTheme.typography.labelLarge)
}

@Composable
internal fun ConnectionLabel(connection: ConnectionState) {
    val label = when (connection) {
        ConnectionState.LIVE -> "Live"
        ConnectionState.CONNECTING -> "Connecting"
        ConnectionState.RECONNECTING -> "Reconnecting"
        ConnectionState.STALE -> "Stale price"
        ConnectionState.PAUSED -> "Paused"
    }
    val color = when (connection) {
        ConnectionState.LIVE -> Mint
        ConnectionState.STALE, ConnectionState.RECONNECTING -> Amber
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.size(7.dp).background(color, CircleShape))
        Text(label, color = color, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun InlineNotice(message: String, isError: Boolean, action: String? = null, onAction: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = if (isError) colors.errorContainer else colors.primaryContainer,
        shape = MaterialTheme.shapes.small
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(message, style = MaterialTheme.typography.bodyMedium,
                color = if (isError) colors.onErrorContainer else colors.onPrimaryContainer)
            if (action != null && onAction != null) {
                TextButton(onClick = onAction) { Text(action) }
            }
        }
    }
}

@Composable
internal fun BrandMark(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Surface(modifier.size(34.dp), shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer) {
        Canvas(Modifier.fillMaxSize().padding(6.dp)) {
            val s = size.width / 24f
            fun point(x: Float, y: Float) = Offset(x * s, y * s)
            val stroke = 2f * s
            drawLine(color, point(3f, 20f), point(9f, 13f), stroke, StrokeCap.Round)
            drawLine(color, point(9f, 13f), point(14f, 16f), stroke, StrokeCap.Round)
            drawLine(color, point(14f, 16f), point(21f, 5f), stroke, StrokeCap.Round)
            drawLine(color, point(15f, 5f), point(21f, 5f), stroke, StrokeCap.Round)
            drawLine(color, point(21f, 5f), point(21f, 11f), stroke, StrokeCap.Round)
        }
    }
}

internal enum class TradingTab(val label: String) { TRADE("Trade"), PORTFOLIO("Portfolio"), ACTIVITY("Activity") }

/** Simple line icons avoid an icon-pack dependency; the navigation item supplies the label. */
@Composable
internal fun TabGlyph(tab: TradingTab) {
    val color = LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        val s = size.width / 24f
        fun p(x: Float, y: Float) = Offset(x * s, y * s)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(color, p(x1, y1), p(x2, y2), 1.7f * s, StrokeCap.Round)
        when (tab) {
            TradingTab.TRADE -> {
                for ((x, y1, y2) in listOf(Triple(5f, 5f, 20f), Triple(12f, 2f, 17f), Triple(19f, 7f, 22f))) {
                    line(x, y1, x, y2)
                    drawRoundRect(color, p(x - 2f, y1 + 4f), Size(4f * s, 7f * s), CornerRadius(s))
                }
            }
            TradingTab.PORTFOLIO -> {
                drawRoundRect(color, p(3f, 6f), Size(18f * s, 14f * s), CornerRadius(3f * s), style = Stroke(1.7f * s))
                line(4f, 6f, 15f, 3f)
                line(15f, 3f, 19f, 6f)
                line(16f, 12f, 21f, 12f)
                drawCircle(color, 1.1f * s, p(16f, 15f))
            }
            TradingTab.ACTIVITY -> {
                drawRoundRect(color, p(4f, 3f), Size(16f * s, 18f * s), CornerRadius(3f * s), style = Stroke(1.7f * s))
                line(8f, 8f, 16f, 8f)
                line(8f, 12f, 16f, 12f)
                line(8f, 16f, 13f, 16f)
            }
        }
    }
}
