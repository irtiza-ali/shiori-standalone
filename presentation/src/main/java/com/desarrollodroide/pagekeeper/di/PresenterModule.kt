package com.desarrollodroide.pagekeeper.di

import com.desarrollodroide.pagekeeper.BuildConfig
import com.desarrollodroide.pagekeeper.ui.feed.FeedViewModel
import com.desarrollodroide.pagekeeper.ui.archive.ArchiveViewModel
import com.desarrollodroide.pagekeeper.ui.tags.TagsViewModel
import com.desarrollodroide.pagekeeper.ui.login.LoginViewModel
import com.desarrollodroide.pagekeeper.ui.bookmarkeditor.BookmarkViewModel
import com.desarrollodroide.pagekeeper.ui.readablecontent.ReadableContentViewModel
import com.desarrollodroide.pagekeeper.ui.settings.SettingsViewModel
import com.desarrollodroide.pagekeeper.ui.settings.crash.CrashLogViewModel
import com.desarrollodroide.pagekeeper.ui.settings.logcat.NetworkLogViewModel
import org.koin.dsl.module
import org.koin.core.module.dsl.viewModel

fun presenterModule() = module {

    if (!BuildConfig.STANDALONE) viewModel {
        LoginViewModel(
            loginUseCase = get(),
            refreshTokenUseCase = get(),
            settingsPreferenceDataSource = get(),
            livenessUseCase = get(),
            savedStateHandle = get(),
        )
    }

    viewModel {
        TagsViewModel(
            getTagsUseCase = get(),
            createTagUseCase = get(),
            renameTagUseCase = get(),
            deleteTagUseCase = get(),
            settingsPreferenceDataSource = if (BuildConfig.STANDALONE) null else get(),
        )
    }

    viewModel {
        FeedViewModel(
            bookmarkDatabase = get(),
            settingsPreferenceDataSource = get(),
            getTagsUseCase = get(),
            deleteBookmarkUseCase = get(),
            updateBookmarkCacheUseCase = get(),
            getLocalPagingBookmarksUseCase = get(),
            downloadFileUseCase = if (BuildConfig.STANDALONE) null else get(),
            getAllRemoteBookmarksUseCase = get(),
            deleteLocalBookmarkUseCase = get(),
            syncManager = get(),
            bookmarksRepository = get(),
            tagsRepository = get(),
            localLibrary = if (BuildConfig.STANDALONE) get() else null,
        )
    }

    viewModel {
        SettingsViewModel(
            settingsPreferenceDataSource = get(),
            bookmarksRepository = get(),
            sendLogoutUseCase = if (BuildConfig.STANDALONE) null else get(),
            themeManager = get(),
            getTagsUseCase = get(),
            imageLoader = get(),
            syncWorks = get(),
            networkLogger = if (BuildConfig.STANDALONE) null else get(),
            changeServerUrlUseCase = if (BuildConfig.STANDALONE) null else get(),
            savedStateHandle = get(),
        )
    }

    if (!BuildConfig.STANDALONE) viewModel {
        ArchiveViewModel(settings = get())
    }

    viewModel {
        BookmarkViewModel(
            bookmarkDatabase = get(),
            bookmarkAdditionUseCase = get(),
            editBookmarkUseCase = get(),
            settingsPreferenceDataSource = get(),
            localLibrary = if (BuildConfig.STANDALONE) get() else null,
        )
    }

    viewModel {
        ReadableContentViewModel(
            getBookmarkReadableContentUseCase = get(),
            settingsPreferenceDataSource = get(),
            bookmarkHtmlDao = get(),
            offlineArticles = if (BuildConfig.STANDALONE) get() else null,
        )
    }

    if (!BuildConfig.STANDALONE) viewModel {
        NetworkLogViewModel(
            logger = get(),
        )
    }

    viewModel {
        CrashLogViewModel(
            settingsPreferenceDataSource = get(),
        )
    }

}
