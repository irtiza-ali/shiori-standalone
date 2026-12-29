package com.desarrollodroide.pagekeeper.ui.readablecontent

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.desarrollodroide.pagekeeper.extensions.asLocalBookmarkDate
import com.desarrollodroide.pagekeeper.ui.theme.ShioriTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TopSectionDateTest {

    @get:Rule
    val rule = createComposeRule()

    private val serverTime = "2026-08-21 14:26:52"

    @Test
    fun theFullScreenHeaderOmitsTheDate() {
        rule.setContent { ShioriTheme { TopSection(title = "Coroutines | Kotlin", onClick = {}) } }

        rule.onNodeWithText(serverTime).assertDoesNotExist()
        rule.onNodeWithText(serverTime.asLocalBookmarkDate()).assertDoesNotExist()
    }

    /** The two pane detail has a header of its own. */
    @Test
    fun thePaneHeaderOmitsTheDate() {
        rule.setContent { ShioriTheme { TopSection(title = "Coroutines | Kotlin", onClick = {}, onClose = {}) } }

        rule.onNodeWithText(serverTime).assertDoesNotExist()
        rule.onNodeWithText(serverTime.asLocalBookmarkDate()).assertDoesNotExist()
    }
}
