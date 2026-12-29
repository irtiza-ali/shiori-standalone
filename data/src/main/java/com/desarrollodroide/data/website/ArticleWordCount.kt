package com.desarrollodroide.data.website

import org.jsoup.Jsoup
import org.jsoup.nodes.Element

private val articleWord = Regex("""[\p{L}\p{N}][\p{L}\p{N}\p{M}]*(?:[’'-][\p{L}\p{N}][\p{L}\p{N}\p{M}]*)*""")

internal fun articleWordCount(html: String): Int =
    articleWordCount(Jsoup.parseBodyFragment(html).body())

internal fun articleWordCount(article: Element): Int = articleWord.findAll(article.text()).count()
