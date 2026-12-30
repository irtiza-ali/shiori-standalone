package com.desarrollodroide.pagekeeper.ui.feed.item

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.desarrollodroide.pagekeeper.R
import com.desarrollodroide.pagekeeper.extensions.isRTLText
import com.desarrollodroide.pagekeeper.ui.components.LocalFeedInListPane

@Composable
fun FullBookmarkView(
    getBookmark: GetBookmark,
    actions: BookmarkActions,
) {
    // Read on every recomposition, not remembered. The feed keys a card on id and modified, and
    // Check brings back the scraped copy under the same id and the same modified (Shiori does not
    // touch it when it scrapes), so the card is recomposed rather than recreated. A remembered
    // derivedStateOf held the first bookmark it saw: Room had the title, the card kept the url.
    val bookmark = getBookmark()
    val isRtl = remember(bookmark.title, bookmark.excerpt) {
        bookmark.title.isRTLText() || bookmark.excerpt.isRTLText()
    }
    val imageUrl = bookmark.imageURL
    val host = remember(bookmark.url) { hostOf(bookmark.url) }

    Column {
        // hasSettledEmpty: the server has already been asked and had nothing. Saying it is
        // still being fetched after that would be the aaaa.pd banner all over again.

        // A fixed height rather than an aspect ratio. Variable height heroes made the feed jump
        // around as each image resolved, and heightIn + aspectRatio only looked like a fix: past
        // about 430dp of card width the two cannot both be satisfied and the title rendered on top
        // of the picture. One number, the same at every width, with or without an image.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
                .height(128.dp)
                .clip(MaterialTheme.shapes.large),
        ) {
            if (bookmark.imageURL.isEmpty()) {
                // The server had no thumbnail. The slot is filled anyway, so an image-less card is
                // not 200dp shorter than the one beside it and the feed does not look broken.
                BookmarkImagePlaceholder(
                    host = host,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                BookmarkImageView(
                    imageUrl = imageUrl,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    loadAsThumbnail = false
                )
            }
            if (bookmark.hasContent) {
                ArchivedBadge(
                    label = "Offline copy",
                    onClick = actions.onManageOfflineArticle,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                )
            }
        }
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = host,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (bookmark.annotationCount > 0) {
                    val open = actions.onOpenAnnotations
                    val modifier = Modifier.weight(1f, fill = false)
                    Text(
                        text = pluralStringResource(
                            R.plurals.bookmark_annotation_count,
                            bookmark.annotationCount,
                            bookmark.annotationCount,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (open != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (open == null) modifier else modifier.clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.reader_annotations),
                            onClick = { open(bookmark) },
                        ).padding(vertical = 2.dp),
                    )
                }
            }
            BookmarkReadingTime(bookmark)
            CompositionLocalProvider(
                LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            ) {
                Text(
                    modifier = Modifier.fillMaxWidth(),
                    text = bookmark.title.ifEmpty { bookmark.url },
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 2
                )
                // No excerpt beside an open article: the pane on the right shows the same text in
                // full, so in the list it would be duplication in the narrowest column on screen.
                if (bookmark.excerpt.isNotEmpty() && !LocalFeedInListPane.current) {
                    Text(
                        modifier = Modifier.fillMaxWidth(),
                        text = bookmark.excerpt,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 2
                    )
                }
            }
            // One chip row when there are tags, nothing at all when there are not. Chips that do
            // not fit are dropped rather than wrapping onto a second row.
            if (bookmark.tags.isNotEmpty()) {
                Box(modifier = Modifier.height(TagRowHeight)) {
                    ClickableCategoriesView(
                        uniqueCategories = bookmark.tags,
                        onClickCategory = actions.onClickCategory
                    )
                }
            }
            ButtonsView(
                getBookmark = getBookmark,
                actions = actions,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** "Archived", over the cover, when the server keeps an offline copy of the page. */
@Composable
private fun ArchivedBadge(label: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val target = if (onClick == null) modifier else modifier
        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        .clickable(role = Role.Button, onClickLabel = stringResource(R.string.offline_manage), onClick = onClick)
    Box(modifier = target, contentAlignment = Alignment.Center) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ) {
            Row(
                modifier = Modifier
                    .padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Archive,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Text(text = label, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** Hero image height. Fixed so a card is the same shape on a phone and in a half width pane. */
private val HeroImageHeight = 200.dp

/**
 * One AssistChip with its touch target. The chip draws 32dp but keeps a 48dp minimum interactive
 * size, and the one-line FlowRow drops a line that does not fit: at 32dp the row came out empty
 * and no card showed its tags.
 */
private val TagRowHeight = 48.dp
