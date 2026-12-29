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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.desarrollodroide.data.local.preferences.ReaderFontSize
import com.desarrollodroide.data.local.preferences.ReaderStyle
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.model.Tag
import com.desarrollodroide.pagekeeper.ui.theme.ShioriTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderControlsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun tapsToggleToolsAndToolsSearchChangeFontAndManageTags() {
        val knownTag = Tag(id = 1, name = "Science")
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
                        onBack = {},
                        onShare = {},
                        onOpenOriginal = {},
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
        val tools = rule.onNodeWithContentDescription("Manage tags")
        tools.assertDoesNotExist()
        article.performTouchInput { click(Offset(centerX, height * 0.25f)) }
        tools.assertIsDisplayed()
        article.performTouchInput { click(Offset(centerX, height * 0.25f)) }
        tools.assertDoesNotExist()
        article.performTouchInput { click(Offset(centerX, height * 0.25f)) }

        rule.onNodeWithContentDescription("Search in article").performClick()
        rule.onNodeWithText("Find in article").performTextInput("search")
        rule.waitUntil(10_000) { rule.onAllNodesWithText("1 / 2").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Next match").performClick()
        rule.onNodeWithText("2 / 2").assertIsDisplayed()
        article.performTouchInput { click(Offset(centerX, height * 0.25f)) }
        tools.assertDoesNotExist()
        article.performTouchInput { click(Offset(centerX, height * 0.25f)) }
        tools.assertIsDisplayed()
        rule.onNodeWithText("Find in article").assertDoesNotExist()

        rule.onNodeWithContentDescription("Reader style").performClick()
        rule.onNodeWithText("Reader style").assertIsDisplayed()
        rule.onNodeWithText("Font").assertDoesNotExist()
        article.assertIsDisplayed()
        rule.onNodeWithText("Sepia").performClick()
        rule.onNodeWithContentDescription("Larger text").performClick()
        rule.onNodeWithText("115%").assertIsDisplayed()
        article.performTouchInput { click(Offset(centerX, height * 0.12f)) }
        tools.assertDoesNotExist()
        article.performTouchInput { click(Offset(centerX, height * 0.12f)) }
        tools.assertIsDisplayed()
        rule.onNodeWithText("Reader style").assertDoesNotExist()

        tools.performClick()
        rule.onNodeWithText("Science").performClick()
        rule.onNodeWithContentDescription("Remove Science").assertIsDisplayed()
        rule.onNodeWithContentDescription("Remove Science").performClick()
        rule.onNodeWithText("Library tags").assertIsDisplayed()
    }
}
