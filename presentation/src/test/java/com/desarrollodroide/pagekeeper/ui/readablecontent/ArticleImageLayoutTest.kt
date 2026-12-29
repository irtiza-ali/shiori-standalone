package com.desarrollodroide.pagekeeper.ui.readablecontent

import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

class ArticleImageLayoutTest {
    @Test
    fun capsPortraitImagesAndPreservesTheirAspectRatio() {
        assertEquals(60 to 240, fitArticleImage(1200, 4800, 360, 240))
        assertEquals(360 to 180, fitArticleImage(1200, 600, 360, 240))
        assertEquals(100 to 50, fitArticleImage(100, 50, 360, 240))
    }
}
