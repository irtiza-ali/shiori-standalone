package com.desarrollodroide.data.website

import org.jsoup.Jsoup

private val articleWord = Regex("""[\p{L}\p{N}][\p{L}\p{N}\p{M}]*(?:[’'-][\p{L}\p{N}][\p{L}\p{N}\p{M}]*)*""")

internal fun articleWordCount(html: String): Int =
    articleWord.findAll(Jsoup.parseBodyFragment(html).body().text()).count()
