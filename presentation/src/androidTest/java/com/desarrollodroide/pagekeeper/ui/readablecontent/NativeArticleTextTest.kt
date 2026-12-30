package com.desarrollodroide.pagekeeper.ui.readablecontent

import android.graphics.Bitmap
import android.text.Spanned
import android.text.style.ImageSpan
import java.io.ByteArrayOutputStream
import java.util.Base64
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
                    heading = ReaderHeading("Bookmark title", "example.com"),
                )
            }
        }
        rule.waitUntil(15_000) {
            rule.runOnIdle {
                val content = reader()?.getChildAt(0) as? ViewGroup
                val text = (content?.getChildAt(1) as? TextView)?.text as? Spanned
                text != null && text.getSpans(0, text.length, AnnotationMarker::class.java).isNotEmpty()
            }
        }
        rule.runOnIdle {
            val content = reader()?.getChildAt(0) as ViewGroup
            assertTrue((content.getChildAt(0) as TextView).text.startsWith("Bookmark title"))
            val text = (content.getChildAt(1) as TextView).text as Spanned
            val span = text.getSpans(0, text.length, AnnotationMarker::class.java).single()
            assertEquals(quote, text.subSequence(text.getSpanStart(span), text.getSpanEnd(span)).toString())
            assertTrue(navigation.jump?.invoke(annotation.id) == true)
        }
        rule.waitUntil(10_000) { rule.runOnIdle { (reader()?.scrollY ?: 0) > 0 } }
    }

    @Test
    fun loadedImagesTakeTheirOwnLinesAndLeaveRoomForFollowingText() {
        val bitmap = Bitmap.createBitmap(320, 160, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.RED)
        val png = ByteArrayOutputStream().apply { bitmap.compress(Bitmap.CompressFormat.PNG, 100, this) }
        bitmap.recycle()
        val image = """<img src="data:image/png;base64,${Base64.getEncoder().encodeToString(png.toByteArray())}">"""
        val html = "<p>Before image$image After image</p>" +
            "<p>A separate paragraph keeps the next illustration far below the initial viewport.</p>".repeat(40) +
            "<p>Before second$image After second</p>"
        rule.setContent {
            ShioriTheme {
                NativeArticleText(
                    html = html, isRtl = false, fontSizePercent = 100,
                    modifier = Modifier.width(300.dp).height(350.dp), onProgress = {},
                )
            }
        }

        fun awaitImage(index: Int) = rule.waitUntil(15_000) {
            rule.runOnIdle {
                val view = reader()?.getChildAt(0) as? TextView
                val text = view?.text as? Spanned
                val spans = text?.let { source ->
                    source.getSpans(0, source.length, ImageSpan::class.java).sortedBy(source::getSpanStart)
                }.orEmpty()
                spans.getOrNull(index)?.drawable?.bounds?.height()?.let { it > 0 } == true && view?.layout != null
            }
        }

        fun checkImage(index: Int, before: String, after: String) {
            val scroll = requireNotNull(reader())
            val view = scroll.getChildAt(0) as TextView
            val text = view.text as Spanned
            val layout = view.layout
            val span = text.getSpans(0, text.length, ImageSpan::class.java).sortedBy(text::getSpanStart)[index]
            val line = layout.getLineForOffset(text.getSpanStart(span))
            assertTrue(layout.getLineForOffset(text.indexOf(before)) < line)
            assertTrue(layout.getLineForOffset(text.indexOf(after)) > line)
            assertTrue(layout.getLineBottom(line) - layout.getLineTop(line) >= span.drawable.bounds.height())
        }

        awaitImage(0)
        rule.runOnIdle {
            checkImage(0, "Before image", "After image")
            val scroll = requireNotNull(reader())
            val view = scroll.getChildAt(0) as TextView
            scroll.scrollTo(0, view.height - scroll.height)
        }
        awaitImage(1)
        rule.runOnIdle {
            checkImage(0, "Before image", "After image")
            checkImage(1, "Before second", "After second")
        }
    }

    private fun reader(): ScrollView? =
        rule.activity.findViewById<View>(android.R.id.content).readerDescendant()

    private fun View.readerDescendant(): ScrollView? = when (this) {
        is ScrollView -> this
        is ViewGroup -> children.firstNotNullOfOrNull { it.readerDescendant() }
        else -> null
    }
}
