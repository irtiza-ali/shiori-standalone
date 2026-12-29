package com.desarrollodroide.pagekeeper.ui.feed

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.desarrollodroide.data.helpers.BookmarkViewType
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.model.Tag
import com.desarrollodroide.pagekeeper.ui.theme.ShioriTheme
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What a tap on a card does, through the feed itself: the callbacks were wired to nothing there. */
@RunWith(AndroidJUnit4::class)
class FeedCardActionsTest {

    @get:Rule
    val rule = createComposeRule()

    private val log = mutableListOf<String>()

    private val actions = FeedActions(
        onBookmarkSelect = { log += "open" },
        onRefreshFeed = {},
        onEditBookmark = {},
        onDeleteBookmark = {},
        onShareBookmark = {},
        onFetchDetails = {},
        onToggleSelection = { log += "select ${it.id}" },
        onClickTag = { log += "tag ${it.name}" },
    )

    private val tagged = Bookmark.mock().copy(id = 42, title = "Kotlin docs", tags = listOf(Tag(id = 7, name = "kotlin")))

    /** On the server, with nothing scraped: a dead link, a pdf. */
    private val unscraped = tagged.copy(excerpt = "", imageURL = "", hasContent = false, tags = emptyList())

    private fun showFeed(
        bookmark: Bookmark,
        viewType: BookmarkViewType = BookmarkViewType.FULL,
        selectedIds: Set<Int> = emptySet(),
        actions: FeedActions = this.actions,
    ) {
        val pages = flowOf(PagingData.from(listOf(bookmark)))
        rule.setContent {
            ShioriTheme {
                FeedView(
                    actions = actions,
                    viewType = viewType,
                    bookmarksPagingItems = pages.collectAsLazyPagingItems(),
                    tagToHide = null,
                    showOnlyHiddenTag = false,
                    selectedIds = selectedIds,
                )
            }
        }
    }

    @Test
    fun appendingBookmarksKeepsTheVisiblePage() {
        val bookmarks = List(120) { index -> unscraped.copy(id = 120 - index, title = "Bookmark $index") }
        val pager = Pager(PagingConfig(pageSize = 30, prefetchDistance = 2, enablePlaceholders = false)) {
            object : PagingSource<Int, Bookmark>() {
                override fun getRefreshKey(state: PagingState<Int, Bookmark>): Int? = null

                override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Bookmark> {
                    val start = params.key ?: 0
                    val end = minOf(start + params.loadSize, bookmarks.size)
                    return LoadResult.Page(
                        data = bookmarks.subList(start, end),
                        prevKey = null,
                        nextKey = end.takeIf { it < bookmarks.size },
                    )
                }
            }
        }
        lateinit var items: LazyPagingItems<Bookmark>
        rule.setContent {
            ShioriTheme {
                items = pager.flow.collectAsLazyPagingItems()
                FeedView(
                    actions = actions,
                    viewType = BookmarkViewType.SMALL,
                    bookmarksPagingItems = items,
                    tagToHide = null,
                    showOnlyHiddenTag = false,
                )
            }
        }

        rule.waitUntil(5_000) { items.itemCount == 90 }
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(89)
        rule.waitUntil(5_000) { items.itemCount == 120 }
        rule.onNodeWithText("Bookmark 89").assertIsDisplayed()
    }

    @Test
    fun tappingATagOnACardFiltersByIt() {
        showFeed(tagged)

        rule.onNodeWithText("kotlin").performClick()

        assertEquals(listOf("tag kotlin"), log)
    }

    /** While picking, every tap on a card picks it. Filtering would take the picked ones away. */
    @Test
    fun tappingATagWhilePickingPicksTheCard() {
        showFeed(tagged, selectedIds = setOf(1))

        rule.onNodeWithText("kotlin").performClick()

        assertEquals(listOf("select 42"), log)
    }

    /** It pointed at a button that is not there for them. */
    @Test
    fun anEmptyLibraryDoesNotSuggestAddingToWhoCannot() {
        rule.setContent { ShioriTheme { NoContentView(canAdd = false, onRefresh = {}) } }

        rule.onNodeWithText("No bookmarks yet").assertExists()
        rule.onNodeWithText("+ button", substring = true).assertDoesNotExist()
    }
}
