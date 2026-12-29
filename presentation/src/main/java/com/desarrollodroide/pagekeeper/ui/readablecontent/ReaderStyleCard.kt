package com.desarrollodroide.pagekeeper.ui.readablecontent

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.desarrollodroide.data.local.preferences.ReaderBackground
import com.desarrollodroide.data.local.preferences.ReaderFontSize
import com.desarrollodroide.data.local.preferences.ReaderSpacing
import com.desarrollodroide.data.local.preferences.ReaderStyle

@Composable
internal fun ReaderStyleCard(
    style: ReaderStyle,
    fontSize: ReaderFontSize,
    maxHeight: Dp,
    onFontSize: (ReaderFontSize) -> Unit,
    onStyleChange: ((ReaderStyle) -> ReaderStyle) -> Unit,
    onClose: () -> Unit,
) {
    val scroll = rememberScrollState()
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth().heightIn(max = maxHeight),
        color = scheme.surfaceContainerHigh,
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 8.dp,
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().background(scheme.primaryContainer).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Reader style",
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, "Close reader style", tint = scheme.onPrimaryContainer)
                }
            }
            Box(
                Modifier.weight(1f, fill = false)
                    .padding(horizontal = 12.dp)
                    .styleScrollbar(scroll, scheme.onSurfaceVariant),
            ) {
                Column(Modifier.verticalScroll(scroll).padding(end = 10.dp, bottom = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Text size", modifier = Modifier.weight(1f))
                        val index = fontSize.ordinal
                        IconButton(
                            onClick = { onFontSize(ReaderFontSize.entries[index - 1]) },
                            enabled = index > 0,
                        ) { Icon(Icons.Filled.ExpandMore, "Smaller text") }
                        Text("${fontSize.percent}%")
                        IconButton(
                            onClick = { onFontSize(ReaderFontSize.entries[index + 1]) },
                            enabled = index < ReaderFontSize.entries.lastIndex,
                        ) { Icon(Icons.Filled.ExpandLess, "Larger text") }
                    }
                    StyleOptions("Background", ReaderBackground.entries, style.background, listOf("App", "Paper", "Sepia", "Dark")) {
                        onStyleChange { style -> style.copy(background = it) }
                    }
                    val spacing = listOf("Compact", "Standard", "Roomy")
                    StyleOptions("Line spacing", ReaderSpacing.entries, style.lineSpacing, spacing) {
                        onStyleChange { style -> style.copy(lineSpacing = it) }
                    }
                    StyleOptions("Paragraph spacing", ReaderSpacing.entries, style.paragraphSpacing, spacing) {
                        onStyleChange { style -> style.copy(paragraphSpacing = it) }
                    }
                    StyleOptions("Margins", ReaderSpacing.entries, style.margins, listOf("Narrow", "Standard", "Wide")) {
                        onStyleChange { style -> style.copy(margins = it) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Show images", modifier = Modifier.weight(1f))
                        Switch(
                            checked = style.showImages,
                            onCheckedChange = { show -> onStyleChange { it.copy(showImages = show) } },
                            modifier = Modifier.semantics { contentDescription = "Show images" },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> StyleOptions(
    label: String,
    options: List<T>,
    selection: T,
    labels: List<String>,
    onSelect: (T) -> Unit,
) {
    Text(label, style = MaterialTheme.typography.labelLarge)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEachIndexed { index, option ->
            FilterChip(selected = option == selection, onClick = { onSelect(option) }, label = { Text(labels[index]) })
        }
    }
}


private fun Modifier.styleScrollbar(scroll: ScrollState, color: Color) = drawWithContent {
    drawContent()
    val range = scroll.maxValue
    if (range == 0 || range == Int.MAX_VALUE || size.height == 0f) return@drawWithContent
    val width = 4.dp.toPx()
    val thumbHeight = (size.height * size.height / (size.height + range))
        .coerceIn(minOf(24.dp.toPx(), size.height), size.height)
    val top = (size.height - thumbHeight) * scroll.value / range
    val left = if (layoutDirection == LayoutDirection.Ltr) size.width - width else 0f
    drawRoundRect(
        color = color,
        topLeft = Offset(left, top),
        size = Size(width, thumbHeight),
        cornerRadius = CornerRadius(width / 2),
    )
}
