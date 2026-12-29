package com.desarrollodroide.pagekeeper.ui.readablecontent

import android.text.method.ArrowKeyMovementMethod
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

    private fun reader(): ScrollView? =
        rule.activity.findViewById<View>(android.R.id.content).readerDescendant()

    private fun View.readerDescendant(): ScrollView? = when (this) {
        is ScrollView -> this
        is ViewGroup -> children.firstNotNullOfOrNull { it.readerDescendant() }
        else -> null
    }
}
