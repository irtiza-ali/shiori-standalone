package com.desarrollodroide.pagekeeper.navigation

import androidx.navigation.NavType
import androidx.navigation.navArgument

sealed class NavItem(
    internal val baseRoute: String,
    private val navArgs: List<NavArgs> = emptyList()
) {
    data object HomeNavItem : NavItem("home")
    data object AddBookmarkNavItem : NavItem("add_bookmark")
    data object SettingsNavItem : NavItem("settings")
    data object TagsNavItem : NavItem("tags")
    data object TermsOfUseNavItem : NavItem("termsOfUse")
    data object PrivacyPolicyNavItem : NavItem("privacyPolicy")
    data object ReadableContentNavItem : NavItem("readable_content/{bookmarkId}?annotations={annotations}") {
        fun createRoute(bookmarkId: Int, annotations: Boolean = false): String {
            return "readable_content/$bookmarkId?annotations=$annotations"
        }
    }
    val route = run {
        val argValues = navArgs.map { "{${it.key}}" }
        listOf(baseRoute)
            .plus(argValues)
            .joinToString("/")
    }

    val args = navArgs.map {
        navArgument(it.key) { type = it.navType }
    }
}

enum class NavArgs(val key: String, val navType: NavType<*>)
