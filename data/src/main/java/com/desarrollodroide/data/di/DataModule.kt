package com.desarrollodroide.data.di

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.work.WorkManager
import com.desarrollodroide.data.backup.LibraryBackup
import com.desarrollodroide.data.website.BookmarkThumbnails
import com.desarrollodroide.data.website.OfflineArticles
import com.desarrollodroide.data.website.WebsiteMetadataQueue
import com.desarrollodroide.common.result.ErrorHandler
import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource
import com.desarrollodroide.data.local.preferences.SettingsPreferencesDataSourceImpl
import com.desarrollodroide.data.local.preferences.LegacyPreferenceMigration
import com.desarrollodroide.data.repository.ErrorHandlerImpl
import com.desarrollodroide.data.repository.SettingsRepository
import com.desarrollodroide.data.repository.SettingsRepositoryImpl
import com.desarrollodroide.data.repository.LocalBookmarkLibrary
import com.desarrollodroide.data.repository.BookmarkAnnotations
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

fun dataModule() = module {

    single {
        val context = androidContext()
        SettingsPreferencesDataSourceImpl(
            PreferenceDataStoreFactory.create(
                corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
                migrations = listOf(LegacyPreferenceMigration(
                    systemFile = context.preferencesDataStoreFile("system_data"),
                    hiddenTagFile = context.preferencesDataStoreFile("hide_tag_data"),
                )),
                produceFile = { context.preferencesDataStoreFile("user_data") },
            )
        ) as SettingsPreferenceDataSource
    }

    single { SettingsRepositoryImpl(
        settingsPreferenceDataSource = get()
    ) as SettingsRepository }

    single { WorkManager.getInstance(get<Context>()) }
    single { ErrorHandlerImpl() as ErrorHandler }
    single { BookmarkAnnotations(get()) }

    single { BookmarkThumbnails(androidContext().filesDir, androidContext().cacheDir) }
    single { WebsiteMetadataQueue(workManager = get()) }
    single { OfflineArticles(database = get(), work = get()) }
    single { LibraryBackup(database = get(), preferences = get(), cacheDir = androidContext().cacheDir, thumbnails = get()) }
    single {
        LocalBookmarkLibrary(
            database = get(), errorHandler = get(), websiteQueue = get(),
            offlineArticles = get(), preferences = get(), thumbnails = get(),
        )
    }
}
