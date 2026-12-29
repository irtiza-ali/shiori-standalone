package com.desarrollodroide.pagekeeper.ui.feed.item

import androidx.compose.ui.res.stringResource
import com.desarrollodroide.pagekeeper.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp

/**
 * A bookmark's actions, as one connected group: the ends are rounded, the joins between buttons
 * are tight, so the row reads as a single control rather than loose icons.
 *
 * Built from plain buttons, not the Expressive ButtonGroup. ButtonGroup crashes when measured inside
 * a lazy list: ButtonGroupMeasurePolicy builds constraints with maxWidth below minWidth and throws,
 * taking the whole feed down on the first frame. See BookmarkItemLayoutTest, which fails against
 * ButtonGroup and passes against this.
 */
@Composable
fun ButtonsView(
    getBookmark: GetBookmark,
    actions: BookmarkActions,
    modifier: Modifier = Modifier,
) {
    val editIcon = rememberVectorPainter(Icons.Outlined.Edit)
    val shareIcon = rememberVectorPainter(Icons.Outlined.Share)
    val websiteIcon = rememberVectorPainter(Icons.Outlined.CloudDownload)
    val deleteIcon = rememberVectorPainter(Icons.Outlined.Delete)
    val error = MaterialTheme.colorScheme.error
    val items = remember(actions, getBookmark, error, editIcon, shareIcon, websiteIcon, deleteIcon) {
        buildList {
            actions.onClickEdit?.let { edit ->
                add(CardAction(R.string.action_edit, editIcon) { edit(getBookmark) })
            }
            add(CardAction(R.string.action_share, shareIcon) { actions.onClickShare(getBookmark) })
            actions.onFetchDetails?.let { fetch ->
                add(CardAction(R.string.bookmark_fetch_details, websiteIcon) { fetch(getBookmark) })
            }
            actions.onClickDelete?.let { delete ->
                add(CardAction(R.string.action_delete, deleteIcon, error) { delete(getBookmark) })
            }
        }
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, item ->
            FilledIconButton(
                onClick = item.onClick,
                // 48dp tall, so the button is its own touch target and the minimum interactive
                // size does not pad gaps between the joined shapes.
                modifier = Modifier.size(width = 52.dp, height = 48.dp),
                shape = connectedShape(index, items.size),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = item.tint ?: MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            ) {
                Icon(painter = item.icon, contentDescription = stringResource(item.description))
            }
        }
    }
}

private class CardAction(
    val description: Int,
    val icon: Painter,
    val tint: Color? = null,
    val onClick: () -> Unit,
)

/** Rounded outer ends, tight inner joins. One button on its own is simply round. */
private val LeadingActionShape = RoundedCornerShape(
    topStart = 24.dp, bottomStart = 24.dp, topEnd = 8.dp, bottomEnd = 8.dp,
)
private val TrailingActionShape = RoundedCornerShape(
    topStart = 8.dp, bottomStart = 8.dp, topEnd = 24.dp, bottomEnd = 24.dp,
)
private val MiddleActionShape = RoundedCornerShape(8.dp)

private fun connectedShape(index: Int, count: Int): Shape = when {
    count == 1 -> CircleShape
    index == 0 -> LeadingActionShape
    index == count - 1 -> TrailingActionShape
    else -> MiddleActionShape
}
