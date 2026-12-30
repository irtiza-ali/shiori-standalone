package com.desarrollodroide.pagekeeper.navigation

import androidx.activity.compose.LocalActivity
import androidx.lifecycle.ViewModelStoreOwner
import org.koin.androidx.compose.koinViewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.desarrollodroide.data.helpers.SHIORI_STANDALONE_GITHUB_URL
import com.desarrollodroide.pagekeeper.ui.feed.FeedRoute
import com.desarrollodroide.pagekeeper.ui.feed.FeedViewModel
import com.desarrollodroide.pagekeeper.ui.settings.PrivacyPolicyScreen
import com.desarrollodroide.pagekeeper.ui.settings.SettingsScreen
import com.desarrollodroide.pagekeeper.ui.tags.TagsScreen
import com.desarrollodroide.pagekeeper.ui.settings.TermsOfUseScreen
import com.desarrollodroide.pagekeeper.ui.readablecontent.ReadableContentScreen
import androidx.compose.runtime.*
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.pagekeeper.ui.bookmarkeditor.BookmarkEditorScreen
import com.desarrollodroide.pagekeeper.ui.bookmarkeditor.BookmarkEditorType

@Composable
fun HomeNavGraph(
    feedViewModel: FeedViewModel,
    openUrlInBrowser: (String) -> Unit,
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = NavItem.HomeNavItem.route
    ) {
        composable(NavItem.HomeNavItem.route) {
            FeedRoute(
                feedViewModel = feedViewModel,
                onAddManuallyClick = {
                    navController.navigate(NavItem.AddBookmarkNavItem.route) { launchSingleTop = true }
                },
                onNavigateToSettings = { navController.navigate(NavItem.SettingsNavItem.route) },
                onNavigateToTags = { navController.navigate(NavItem.TagsNavItem.route) },
                onOpenAnnotations = { bookmarkId ->
                    navController.navigate(NavItem.ReadableContentNavItem.createRoute(bookmarkId, annotations = true))
                },
                onOpenReadableContent = { bookmarkId ->
                    navController.navigate(
                        NavItem.ReadableContentNavItem.createRoute(bookmarkId = bookmarkId)
                    )
                },
            )
        }
        composable(NavItem.AddBookmarkNavItem.route) {
            BookmarkEditorScreen(
                pageTitle = "Add a link",
                bookmarkEditorType = BookmarkEditorType.ADD_MANUALLY,
                bookmark = remember {
                    Bookmark(
                        url = "", title = "", tags = emptyList(),
                    )
                },
                onBack = { navController.navigateUp() },
            )
        }
        composable(NavItem.SettingsNavItem.route) { entry ->
            val owner = (LocalActivity.current as? ViewModelStoreOwner) ?: entry
            SettingsScreen(
                settingsViewModel = koinViewModel(viewModelStoreOwner = owner),
                backupViewModel = koinViewModel(viewModelStoreOwner = owner),
                onNavigateToPrivacyPolicy = {
                    navController.navigate(NavItem.PrivacyPolicyNavItem.route)
                },
                onNavigateToTermsOfUse = {
                    navController.navigate(NavItem.TermsOfUseNavItem.route)
                },
                onBack = {
                    navController.navigateUp()
                },
                onNavigateToSourceCode = {
                    openUrlInBrowser.invoke(
                        SHIORI_STANDALONE_GITHUB_URL
                    )
                },
                onNavigateToTags = {
                    navController.navigate(NavItem.TagsNavItem.route)
                }
            )
        }
        composable(NavItem.TagsNavItem.route) {
            TagsScreen(
                tagsViewModel = koinViewModel(),
                onBack = {
                    navController.navigateUp()
                },
                onOpenTag = { tag ->
                    feedViewModel.showOnlyTag(tag)
                    // To the library even when Tags was opened from Settings.
                    navController.popBackStack(NavItem.HomeNavItem.route, inclusive = false)
                },
            )
        }
        composable(NavItem.TermsOfUseNavItem.route) {
            TermsOfUseScreen(
                onBack = {
                    navController.navigateUp()
                }
            )
        }
        composable(NavItem.PrivacyPolicyNavItem.route) {
            PrivacyPolicyScreen(
                onBack = {
                    navController.navigateUp()
                }
            )
        }

        composable(
            route = NavItem.ReadableContentNavItem.route,
            arguments = listOf(
                navArgument("bookmarkId") { type = NavType.IntType },
                navArgument("annotations") { type = NavType.BoolType; defaultValue = false }
            )
        ) { backStackEntry ->
            val bookmarkId = backStackEntry.arguments?.getInt("bookmarkId") ?: 0
            ReadableContentScreen(
                readableContentViewModel = koinViewModel(),
                bookmarkId = bookmarkId,
                openAnnotations = backStackEntry.arguments?.getBoolean("annotations") == true,
                onBack = { navController.navigateUp() },
                openUrlInBrowser = openUrlInBrowser,
            )
        }
    }
}
