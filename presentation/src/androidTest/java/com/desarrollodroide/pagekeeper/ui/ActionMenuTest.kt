package com.desarrollodroide.pagekeeper.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.model.Tag
import com.desarrollodroide.pagekeeper.ui.feed.item.BookmarkActions
import com.desarrollodroide.pagekeeper.ui.feed.item.ButtonsView
import com.desarrollodroide.pagekeeper.ui.tags.TagsList
import com.desarrollodroide.pagekeeper.ui.theme.ShioriTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ActionMenuTest {

    @get:Rule
    val rule = createComposeRule()

    /** A bookmark the server has accepted. Temporary ids are timestamps, so they are large. */
    private val saved = Bookmark.mock().copy(id = 42)

    private fun recordingActions(log: MutableList<String>) = BookmarkActions(
        onClickEdit = { log += "edit" },
        onClickDelete = { log += "delete" },
        onClickShare = { log += "share" },
        onClickCategory = { log += "category" },
        onClickBookmark = { log += "bookmark" },
        onFetchDetails = { log += "sync" },
    )

    private fun setCardActions(bookmark: Bookmark, log: MutableList<String>) {
        rule.setContent {
            ShioriTheme {
                ButtonsView(
                    getBookmark = { bookmark },
                    actions = recordingActions(log),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    @Test
    fun everyBookmarkOffersEditShareAndDelete() {
        setCardActions(saved, mutableListOf())

        rule.onNodeWithContentDescription("Edit").assertIsDisplayed()
        rule.onNodeWithContentDescription("Share").assertIsDisplayed()
        rule.onNodeWithContentDescription("Delete").assertIsDisplayed()
    }

    @Test
    fun eachCardActionInvokesOnlyItsOwnCallback() {
        val log = mutableListOf<String>()
        setCardActions(saved, log)

        rule.onNodeWithContentDescription("Edit").performClick()
        rule.onNodeWithContentDescription("Share").performClick()
        rule.onNodeWithContentDescription("Fetch website details").performClick()
        rule.onNodeWithContentDescription("Delete").performClick()

        assertEquals(listOf("edit", "share", "sync", "delete"), log)
    }

    private fun setTagsList(renamed: MutableList<String>, deleted: MutableList<String>) {
        rule.setContent {
            ShioriTheme {
                TagsList(
                    tags = listOf(Tag(id = 1, name = "android", selected = false, nBookmarks = 3)),
                    onRename = { renamed += it.name },
                    onDelete = { deleted += it.name },
                )
            }
        }
    }

    @Test
    fun theTagOverflowMenuOffersRenameAndDelete() {
        setTagsList(mutableListOf(), mutableListOf())

        rule.onNodeWithContentDescription("Actions for android").performClick()

        rule.onNodeWithText("Rename").assertIsDisplayed()
        rule.onNodeWithText("Delete").assertIsDisplayed()
    }

    @Test
    fun theTagMenuRoutesRenameAndDeleteSeparately() {
        val renamed = mutableListOf<String>()
        val deleted = mutableListOf<String>()
        setTagsList(renamed, deleted)

        rule.onNodeWithContentDescription("Actions for android").performClick()
        rule.onNodeWithText("Rename").performClick()

        assertEquals(listOf("android"), renamed)
        assertTrue("delete must not fire when rename was chosen", deleted.isEmpty())

        rule.onNodeWithContentDescription("Actions for android").performClick()
        rule.onNodeWithText("Delete").performClick()

        assertEquals(listOf("android"), deleted)
        assertEquals("rename must not fire twice", 1, renamed.size)
    }

}
