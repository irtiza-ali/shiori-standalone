package com.desarrollodroide.data.website

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class ArticleWordCountTest {
    @Test
    fun countsVisibleWordsAndIgnoresImageDataAndMarkup() {
        val html = """
            <h1>Reading time</h1>
            <img src="data:image/png;base64,abc123" alt="Photo">
            <p>It's a well-tested café.</p>
            <script>some invisible words</script>
        """.trimIndent()
        assertEquals(6, articleWordCount(html))
        assertEquals(0, articleWordCount("<img src='data:image/png;base64,abc123'>"))
    }
}
