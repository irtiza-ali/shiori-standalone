package com.desarrollodroide.pagekeeper.ui.readablecontent

import androidx.compose.ui.res.stringResource
import com.desarrollodroide.pagekeeper.R
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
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
                    stringResource(R.string.reader_style),
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, stringResource(R.string.reader_style_close), tint = scheme.onPrimaryContainer)
                }
            }
            Box(
                Modifier.weight(1f, fill = false)
                    .padding(horizontal = 12.dp)
                    .styleScrollbar(scroll, scheme.onSurfaceVariant),
            ) {
                Column(Modifier.verticalScroll(scroll).padding(end = 10.dp, bottom = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.reader_text_size), modifier = Modifier.weight(1f))
                        val index = fontSize.ordinal
                        IconButton(
                            onClick = { onFontSize(ReaderFontSize.entries[index - 1]) },
                            enabled = index > 0,
                        ) { Icon(Icons.Filled.ExpandMore, stringResource(R.string.reader_smaller)) }
                        Text(stringResource(R.string.reader_font_percent, fontSize.percent))
                        IconButton(
                            onClick = { onFontSize(ReaderFontSize.entries[index + 1]) },
                            enabled = index < ReaderFontSize.entries.lastIndex,
                        ) { Icon(Icons.Filled.ExpandLess, stringResource(R.string.reader_larger)) }
                    }
                    ReaderBackgroundOptions(style.background) { background ->
                        onStyleChange { it.copy(background = background) }
                    }
                    val spacing = listOf(stringResource(R.string.reader_spacing_compact), stringResource(R.string.reader_spacing_standard), stringResource(R.string.reader_spacing_roomy))
                    StyleOptions(stringResource(R.string.reader_line_spacing), ReaderSpacing.entries, style.lineSpacing, spacing) {
                        onStyleChange { style -> style.copy(lineSpacing = it) }
                    }
                    StyleOptions(stringResource(R.string.reader_paragraph_spacing), ReaderSpacing.entries, style.paragraphSpacing, spacing) {
                        onStyleChange { style -> style.copy(paragraphSpacing = it) }
                    }
                    StyleOptions(stringResource(R.string.reader_margins), ReaderSpacing.entries, style.margins, listOf(stringResource(R.string.reader_margin_narrow), stringResource(R.string.reader_spacing_standard), stringResource(R.string.reader_margin_wide))) {
                        onStyleChange { style -> style.copy(margins = it) }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().toggleable(style.showImages, role = Role.Switch) { show ->
                            onStyleChange { it.copy(showImages = show) }
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.reader_show_images), modifier = Modifier.weight(1f))
                        Switch(checked = style.showImages, onCheckedChange = null)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReaderBackgroundOptions(selection: ReaderBackground, onSelect: (ReaderBackground) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Text(stringResource(R.string.reader_background), style = MaterialTheme.typography.labelLarge)
    FlowRow(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ReaderBackground.entries.forEach { background ->
            val colors = background.readerColors(scheme)
            val label = when (background) {
                ReaderBackground.APP -> R.string.reader_background_app
                ReaderBackground.PAPER -> R.string.reader_background_paper
                ReaderBackground.SEPIA -> R.string.reader_background_sepia
                ReaderBackground.DARK -> R.string.reader_background_dark
                ReaderBackground.AMOLED -> R.string.reader_background_amoled
                ReaderBackground.SLATE -> R.string.reader_background_slate
                ReaderBackground.SAGE -> R.string.reader_background_sage
                ReaderBackground.MIST -> R.string.reader_background_mist
            }
            FilterChip(
                selected = background == selection,
                onClick = { onSelect(background) },
                label = { Text(stringResource(label)) },
                leadingIcon = {
                    Surface(
                        modifier = Modifier.clearAndSetSemantics {},
                        color = colors.surface,
                        contentColor = colors.onSurface,
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, colors.onSurface.copy(alpha = 0.36f)),
                    ) {
                        Text(
                            text = "Aa",
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                },
                modifier = Modifier.semantics { role = Role.RadioButton },
            )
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
    Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEachIndexed { index, option ->
            FilterChip(
                selected = option == selection,
                onClick = { onSelect(option) },
                label = { Text(labels[index]) },
                modifier = Modifier.semantics { role = Role.RadioButton },
            )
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
