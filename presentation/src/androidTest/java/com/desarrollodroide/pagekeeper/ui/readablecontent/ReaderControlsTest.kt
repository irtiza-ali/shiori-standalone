package com.desarrollodroide.pagekeeper.ui.readablecontent

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.desarrollodroide.data.local.preferences.ReaderFontSize
import com.desarrollodroide.data.local.preferences.ReaderStyle
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.model.Tag
import com.desarrollodroide.pagekeeper.ui.theme.ShioriTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderControlsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun readerPillSwitchesPanelsAndKeepsSecondaryActionsInMore() {
        val knownTag = Tag(id = 1, name = "Science")
        var invokedAction: String? = null
        rule.setContent {
            ShioriTheme {
                var visible by remember { mutableStateOf(false) }
                var readerStyle by remember { mutableStateOf(ReaderStyle()) }
                var fontSize by remember { mutableStateOf(ReaderFontSize.STANDARD) }
                var showTags by remember { mutableStateOf(false) }
                var tags by remember { mutableStateOf(emptyList<Tag>()) }
                val readerSearch = remember { ReaderSearch() }
                Box(Modifier.fillMaxSize()) {
                    NativeArticleText(
                        html = "<p>A quick search can find another SEARCH.</p>",
                        isRtl = false,
                        fontSizePercent = fontSize.percent,
                        modifier = Modifier.fillMaxSize().testTag("article"),
                        onProgress = {},
                        onArticleTap = { visible = !visible },
                        search = readerSearch,
                        style = readerStyle,
                    )
                    ReaderControls(
                        visible = visible,
                        bookmark = Bookmark.mock().copy(wordCount = 8),
                        progress = { 0f },
                        fontSize = fontSize,
                        search = readerSearch,
                        onFontSize = { fontSize = it },
                        onTags = { showTags = true },
                        onDismiss = { visible = false },
                        onShare = { invokedAction = "share" },
                        onOpenOriginal = { invokedAction = "original" },
                        annotationCount = 3,
                        onAnnotations = { invokedAction = "annotations" },
                        modifier = Modifier.align(Alignment.BottomCenter),
                        readerStyle = readerStyle,
                        onReaderStyle = { readerStyle = it(readerStyle) },
                    )
                }
                if (showTags) {
                    ReaderTagsDialog(
                        current = tags,
                        libraryTags = listOf(knownTag),
                        hasError = false,
                        onAdd = { tags = listOf(knownTag) },
                        onRemove = { tags = emptyList() },
                        onClose = { showTags = false },
                    )
                }
            }
        }

        val article = rule.onNodeWithTag("article")
        val more = rule.onNodeWithContentDescription("More reader actions")
        more.assertDoesNotExist()
        article.performTouchInput { click(Offset(centerX, height * 0.25f)) }
        more.assertIsDisplayed()
        article.performTouchInput { click(Offset(centerX, height * 0.25f)) }
        more.assertDoesNotExist()
        article.performTouchInput { click(Offset(centerX, height * 0.25f)) }

        rule.onNodeWithText("Manage tags").assertDoesNotExist()
        rule.onNodeWithContentDescription("Notes & Highlights").performClick()
        rule.runOnIdle { assertEquals("annotations", invokedAction) }
        rule.onNodeWithContentDescription("Search in article").performClick()
        more.assertDoesNotExist()
        rule.onNodeWithText("Find in article").performTextInput("search")
        rule.waitUntil(10_000) { rule.onAllNodesWithText("1 / 2").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Next match").performClick()
        rule.onNodeWithText("2 / 2").assertIsDisplayed()
        rule.onNodeWithContentDescription("Close search").performClick()
        more.assertIsDisplayed()
        rule.onNodeWithContentDescription("Search in article").performClick()
        article.performTouchInput { click(Offset(centerX, height * 0.25f)) }
        more.assertDoesNotExist()
        article.performTouchInput { click(Offset(centerX, height * 0.25f)) }
        more.assertIsDisplayed()
        rule.onNodeWithText("Find in article").assertDoesNotExist()

        rule.onNodeWithContentDescription("Reader style").performClick()
        rule.onNodeWithText("Reader style").assertIsDisplayed()
        more.assertDoesNotExist()
        rule.onNodeWithText("Font").assertDoesNotExist()
        article.assertIsDisplayed()
        rule.onNodeWithText("Sepia").performClick()
        rule.onNodeWithContentDescription("Larger text").performClick()
        rule.onNodeWithText("115%").assertIsDisplayed()
        val amoled = rule.onNodeWithText("AMOLED black")
        amoled.performScrollTo().performClick()
        amoled.assertIsSelected()
        val activity = rule.activity
        rule.runOnIdle { activity.onBackPressedDispatcher.onBackPressed() }
        more.assertIsDisplayed()
        rule.onNodeWithContentDescription("Reader style").performClick()
        article.performTouchInput { click(Offset(centerX, height * 0.12f)) }
        more.assertDoesNotExist()
        article.performTouchInput { click(Offset(centerX, height * 0.12f)) }
        more.assertIsDisplayed()
        rule.onNodeWithText("Reader style").assertDoesNotExist()

        more.performClick()
        rule.onNodeWithText("Share link").performClick()
        rule.runOnIdle { assertEquals("share", invokedAction) }
        more.performClick()
        rule.onNodeWithText("Open original in browser").performClick()
        rule.runOnIdle { assertEquals("original", invokedAction) }
        more.performClick()
        rule.onNodeWithText("Manage tags").performClick()
        rule.onNodeWithText("Science").performClick()
        rule.onNodeWithContentDescription("Remove Science").assertIsDisplayed()
        rule.onNodeWithContentDescription("Remove Science").performClick()
        rule.onNodeWithText("Library tags").assertIsDisplayed()
    }
}
