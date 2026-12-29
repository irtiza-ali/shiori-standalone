package com.desarrollodroide.pagekeeper.ui.feed

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.FloatingToolbarScrollBehavior
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.desarrollodroide.pagekeeper.ui.theme.ShioriTheme

/**
 * The library's tools, floating at the bottom: a bar in the brand's colours, the way the Libraries
 * for developers app has it, with tags, sync and settings as plain icons, and adding a bookmark
 * as a button of its own to its right, in the strong colour.
 *
 * These used to be app bar actions. Down here they are within reach of a thumb, and the header is
 * left with search and the tag filter, which are about what the list shows rather than about the
 * app.
 *
 * [scrollBehavior] slides it all away while the list is read downwards, so it stops covering the
 * cards, and brings it back on the way up.
 *
 * also the place to see that nothing is waiting, and a button that comes and goes moves the others
 * around under the finger.
 *
 * [onAddClick] is null when the account cannot add bookmarks, and then the button is not there.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LibraryToolbar(
    onAddClick: (() -> Unit)?,
    onTagsClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    scrollBehavior: FloatingToolbarScrollBehavior? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val tools: @Composable RowScope.() -> Unit = {
        ToolbarButton(icon = Icons.Outlined.Sell, description = "Tags", onClick = onTagsClick)

        ToolbarButton(icon = Icons.Outlined.Settings, description = "Settings", onClick = onSettingsClick)
    }
    if (onAddClick == null) {
        HorizontalFloatingToolbar(
            expanded = true,
            modifier = modifier,
            colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
            scrollBehavior = scrollBehavior,
            content = tools,
        )
        return
    }
    HorizontalFloatingToolbar(
        expanded = true,
        floatingActionButton = {
            FloatingToolbarDefaults.VibrantFloatingActionButton(
                onClick = onAddClick,
                containerColor = scheme.primary,
                contentColor = scheme.onPrimary,
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add bookmark", modifier = Modifier.size(28.dp))
            }
        },
        modifier = modifier,
        colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
        scrollBehavior = scrollBehavior,
        content = tools,
    )
}

/** A toolbar icon that squares off while it is pressed: the Expressive way of showing the touch. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ToolbarButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit = { Icon(icon, contentDescription = null) },
) {
    IconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        content()
    }
}

/** The list's scrolling, handed down to the grid so it can move [LibraryToolbar] out of the way. */
internal val LocalToolbarScrollConnection = staticCompositionLocalOf<NestedScrollConnection?> { null }

/**
 * What can be done to the picked bookmarks, in the place the library's tools float: add tags,
 * update their cache, delete them. Labelled, unlike the library's tools, because these act on
 * several bookmarks at once. [onDelete] is optional for reusable layouts.
 * account cannot; adding tags is open to every account.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SelectionToolbar(
    onAddTags: () -> Unit,
    onDelete: (() -> Unit)?,
    onDownloadArticles: () -> Unit,
    onRemoveTags: () -> Unit,
    canRemoveTags: Boolean,
    onFetchDetails: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier,
        colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
            toolbarContainerColor = scheme.inverseSurface,
            toolbarContentColor = scheme.inverseOnSurface,
        ),
    ) {
        SelectionAction(icon = Icons.Outlined.Sell, label = "Add tags", onClick = onAddTags)
        var expanded by remember { mutableStateOf(false) }
        Box {
            ToolbarButton(Icons.Filled.MoreVert, "More selection actions", { expanded = true })
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                listOf(
                    Triple("Download or refresh offline copies", true, onDownloadArticles),
                    Triple("Remove tags", canRemoveTags, onRemoveTags),
                    Triple("Fetch website details", true, onFetchDetails),
                    Triple("Share links", true, onShare),
                ).forEach { (label, enabled, action) ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        enabled = enabled,
                        onClick = {
                            expanded = false
                            action()
                        },
                    )
                }
            }
        }
        if (onDelete != null) {
            SelectionAction(
                icon = Icons.Outlined.Delete,
                label = "Delete",
                onClick = onDelete,
                containerColor = scheme.error,
                contentColor = scheme.onError,
            )
        }
    }
}

@Composable
private fun SelectionAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    containerColor: Color = Color.Transparent,
    contentColor: Color = LocalContentColor.current,
) {
    Button(
        onClick = onClick,
        modifier = Modifier.height(48.dp),
        shape = CircleShape,
        contentPadding = PaddingValues(start = 12.dp, end = 16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = containerColor, contentColor = contentColor),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(label, fontWeight = FontWeight.SemiBold)
    }
}

/** Opens the sync sheet. Counts what is queued, and turns while a job is actually running. */
@Preview
@Composable
private fun LibraryToolbarPreview() {
    ShioriTheme {
        LibraryToolbar(
            onAddClick = { },
            onTagsClick = { },
            onSettingsClick = { },
        )
    }
}
