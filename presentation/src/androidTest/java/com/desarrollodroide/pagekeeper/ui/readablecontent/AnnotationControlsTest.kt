package com.desarrollodroide.pagekeeper.ui.readablecontent

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.desarrollodroide.data.local.preferences.ReaderBackground
import com.desarrollodroide.model.BookmarkAnnotation
import com.desarrollodroide.model.HighlightColor
import com.desarrollodroide.pagekeeper.ui.theme.ShioriTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AnnotationControlsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val passage = BookmarkAnnotation(
        id = 1, bookmarkId = 1, startOffset = 0, endOffset = 7,
        quote = "Passage", color = HighlightColor.YELLOW,
    )

    @Test
    fun pillChangesColorAndTheNoteCardSavesAndRemovesTheNote() {
        var current = passage
        rule.setContent {
            ShioriTheme {
                var annotation by remember { mutableStateOf(passage) }
                var editing by rememberSaveable { mutableStateOf(false) }
                var draft by rememberSaveable { mutableStateOf("") }
                Column {
                    if (editing) {
                        AnnotationNoteCard(
                            annotation = annotation,
                            draft = draft,
                            onDraftChange = { draft = it },
                            articleSurface = Color.White,
                            background = ReaderBackground.PAPER,
                            maxHeight = 380.dp,
                            onColor = {},
                            onSave = {
                                annotation = annotation.copy(note = it)
                                current = annotation
                                editing = false
                            },
                            onRemoveNote = {
                                annotation = annotation.copy(note = null)
                                current = annotation
                                editing = false
                            },
                            onClose = { editing = false },
                        )
                    } else {
                        HighlightPill(
                            annotation, Color.White, ReaderBackground.PAPER,
                            onColor = {
                                annotation = annotation.copy(color = it)
                                current = annotation
                            },
                            onEdit = {
                                draft = annotation.note.orEmpty()
                                editing = true
                            },
                            onCopy = {},
                            onRemove = {},
                        )
                    }
                }
            }
        }
        rule.onNodeWithContentDescription("Blue highlight").performClick()
        rule.onNodeWithContentDescription("Add note").performClick()
        rule.onNode(hasSetTextAction()).performTextReplacement("An attached note")
        rule.onNodeWithText("Save").performClick()
        rule.runOnIdle {
            assertEquals(HighlightColor.BLUE, current.color)
            assertEquals("An attached note", current.note)
        }
        rule.onNodeWithContentDescription("Edit note").performClick()
        rule.onNodeWithContentDescription("Delete note").performClick()
        rule.runOnIdle { assertEquals(null, current.note) }
    }

    @Test
    fun draftSurvivesRestorationWhileTheNoteReloads() {
        val noteLoaded = mutableStateOf(true)
        val restoration = StateRestorationTester(rule)
        restoration.setContent {
            ShioriTheme {
                var draft by rememberSaveable { mutableStateOf("Saved note") }
                if (noteLoaded.value) {
                    AnnotationNoteCard(
                        annotation = passage.copy(note = "Saved note"),
                        draft = draft,
                        onDraftChange = { draft = it },
                        articleSurface = Color.White,
                        background = ReaderBackground.PAPER,
                        maxHeight = 380.dp,
                        onColor = {},
                        onSave = {},
                        onRemoveNote = {},
                        onClose = {},
                    )
                }
            }
        }
        rule.onNode(hasSetTextAction()).performTextReplacement("Unsaved revision")
        rule.runOnIdle { noteLoaded.value = false }
        restoration.emulateSavedInstanceStateRestore()
        rule.runOnIdle { noteLoaded.value = true }
        rule.onNodeWithText("Unsaved revision").assertIsDisplayed()
    }

    @Test
    fun sheetFiltersNotesAndHighlightsAndJumpsToTheSelectedPassage() {
        var target: Long? = null
        rule.setContent {
            ShioriTheme {
                ArticleAnnotationsSheet(
                    listOf(passage, BookmarkAnnotation(id = 2L, bookmarkId = 1, note = "Standalone")),
                    Color.White, ReaderBackground.PAPER,
                    onNewNote = {}, onShare = {}, onCopy = {}, onJump = { target = it },
                    onEdit = {}, onDelete = {}, onClose = {},
                )
            }
        }
        rule.onNodeWithText("Notes", substring = false).performClick()
        rule.onNodeWithText("Standalone").assertIsDisplayed()
        rule.onNodeWithText("Passage").assertDoesNotExist()
        rule.onNodeWithText("Highlights", substring = false).performClick()
        rule.onNodeWithText("Passage").performClick()
        rule.runOnIdle { assertEquals(1L, target) }
    }
}
