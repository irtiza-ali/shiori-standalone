package com.desarrollodroide.pagekeeper.di

import com.desarrollodroide.pagekeeper.ui.bookmarkeditor.BookmarkViewModel
import com.desarrollodroide.pagekeeper.ui.feed.FeedViewModel
import com.desarrollodroide.pagekeeper.ui.readablecontent.ReadableContentViewModel
import com.desarrollodroide.pagekeeper.ui.settings.LibraryBackupViewModel
import com.desarrollodroide.pagekeeper.ui.settings.SettingsViewModel
import com.desarrollodroide.pagekeeper.ui.tags.TagsViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

fun presenterModule() = module {
    viewModel { FeedViewModel(get(), get()) }
    viewModel { TagsViewModel(get()) }
    viewModel { BookmarkViewModel(get(), get()) }
    viewModel { ReadableContentViewModel(get(), get()) }
    viewModel { SettingsViewModel(get(), get(), get(), get(), get()) }
    viewModel { LibraryBackupViewModel(get(), androidContext().contentResolver) }
}
