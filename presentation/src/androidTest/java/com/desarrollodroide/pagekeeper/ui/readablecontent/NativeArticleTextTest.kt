package com.desarrollodroide.pagekeeper.ui.readablecontent

import android.text.Spanned
import android.text.method.ArrowKeyMovementMethod
import com.desarrollodroide.model.BookmarkAnnotation
import com.desarrollodroide.model.HighlightColor
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.children
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.desarrollodroide.pagekeeper.ui.theme.ShioriTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeArticleTextTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun readerKeepsSelectionSupportAndItsPositionAfterReflow() {
        val width = mutableStateOf(300.dp)
        val article = (1..80).joinToString("") {
            "<h3>Section $it</h3><p>" + "Read this article offline. ".repeat(15) + "</p>"
        }
        rule.setContent {
            ShioriTheme {
                NativeArticleText(
                    html = article,
                    isRtl = false,
                    fontSizePercent = 100,
                    modifier = Modifier.width(width.value).height(350.dp),
                    onProgress = {},
                    savedPosition = androidx.compose.runtime.remember { floatArrayOf(0.5f) },
                )
            }
        }

        rule.waitUntil(15_000) {
            rule.runOnIdle {
                val reader = reader()
                reader != null && reader.getChildAt(0).height > reader.height * 2
            }
        }

        val originalWidth = rule.runOnIdle {
            val reader = requireNotNull(reader())
            val text = reader.getChildAt(0) as TextView
            assertTrue(text.isTextSelectable)
            assertTrue(text.movementMethod is ArrowKeyMovementMethod)
            assertEquals(0.5f, reader.scrollY.toFloat() / (text.height - reader.height), 0.06f)
            width.value = 230.dp
            reader.width
        }

        rule.waitUntil(15_000) {
            rule.runOnIdle { reader()?.width != originalWidth }
        }
        rule.runOnIdle {
            val reader = requireNotNull(reader())
            val scrollRange = reader.getChildAt(0).height - reader.height
            assertEquals(0.5f, reader.scrollY.toFloat() / scrollRange, 0.06f)
        }
    }

    @Test
    fun anchorsDecodedRtlTextAndJumpsToTheHighlightedPassage() {
        val navigation = ArticleAnnotationNavigation()
        val quote = "שלום &"
        val annotation = BookmarkAnnotation(
            id = 5, bookmarkId = 1, startOffset = 0, endOffset = quote.length,
            quote = quote, note = "An attached note", color = HighlightColor.GREEN,
        )
        val html = "<p>A separate paragraph at the beginning.</p>".repeat(120) + "<p>שלום &amp; other text.</p>"
        rule.setContent {
            ShioriTheme {
                NativeArticleText(
                    html = html, isRtl = true, fontSizePercent = 100,
                    modifier = Modifier.width(300.dp).height(350.dp), onProgress = {},
                    annotations = listOf(annotation), navigation = navigation,
                )
            }
        }
        rule.waitUntil(15_000) {
            rule.runOnIdle {
                val text = (reader()?.getChildAt(0) as? TextView)?.text as? Spanned
                text != null && text.getSpans(0, text.length, AnnotationMarker::class.java).isNotEmpty()
            }
        }
        rule.runOnIdle {
            val text = (reader()?.getChildAt(0) as TextView).text as Spanned
            val span = text.getSpans(0, text.length, AnnotationMarker::class.java).single()
            assertEquals(quote, text.subSequence(text.getSpanStart(span), text.getSpanEnd(span)).toString())
            assertTrue(navigation.jump?.invoke(annotation.id) == true)
        }
        rule.waitUntil(10_000) { rule.runOnIdle { (reader()?.scrollY ?: 0) > 0 } }
    }

    private fun reader(): ScrollView? =
        rule.activity.findViewById<View>(android.R.id.content).readerDescendant()

    private fun View.readerDescendant(): ScrollView? = when (this) {
        is ScrollView -> this
        is ViewGroup -> children.firstNotNullOfOrNull { it.readerDescendant() }
        else -> null
    }
}
