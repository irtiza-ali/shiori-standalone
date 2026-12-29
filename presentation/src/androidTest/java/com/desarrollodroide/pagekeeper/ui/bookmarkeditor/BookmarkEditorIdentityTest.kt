package com.desarrollodroide.pagekeeper.ui.bookmarkeditor

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.pagekeeper.ui.theme.ShioriTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BookmarkEditorIdentityTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun replacingTheBookmarkReplacesTheEditorFields() {
        val first = Bookmark(id = 1, url = "https://example.test/first", title = "First bookmark")
        val second = Bookmark(id = 2, url = "https://example.test/second", title = "Second bookmark")
        val selected = mutableStateOf(first)
        rule.setContent {
            ShioriTheme {
                BookmarkEditorScreen(
                    pageTitle = "Edit bookmark",
                    bookmarkEditorType = BookmarkEditorType.EDIT,
                    bookmark = selected.value,
                    onBack = {},
                )
            }
        }
        rule.onNodeWithText(first.title).assertIsDisplayed()
        rule.runOnIdle { selected.value = second }
        rule.onNodeWithText(second.title).assertIsDisplayed()
        rule.onNodeWithText(second.url).assertIsDisplayed()
        rule.onNodeWithText(first.title).assertDoesNotExist()
    }
}
