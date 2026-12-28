package com.desarrollodroide.data.di

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.work.WorkManager
import com.desarrollodroide.data.backup.LibraryBackup
import com.desarrollodroide.data.website.OfflineArticles
import com.desarrollodroide.data.website.WebsiteMetadataQueue
import com.desarrollodroide.common.result.ErrorHandler
import com.desarrollodroide.data.helpers.CrashHandler
import com.desarrollodroide.data.helpers.CrashHandlerImpl
import com.desarrollodroide.data.local.datastore.HideTagSerializer
import com.desarrollodroide.data.local.datastore.RememberUserPreferencesSerializer
import com.desarrollodroide.data.local.datastore.SystemPreferencesSerializer
import com.desarrollodroide.data.local.datastore.UserPreferencesSerializer
import com.desarrollodroide.data.local.datastore.createProtoDataStore
import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource
import com.desarrollodroide.data.local.preferences.SettingsPreferencesDataSourceImpl
import com.desarrollodroide.data.repository.BookmarksRepository
import com.desarrollodroide.data.repository.BookmarksRepositoryImpl
import com.desarrollodroide.data.repository.AuthRepository
import com.desarrollodroide.data.repository.AuthRepositoryImpl
import com.desarrollodroide.data.repository.ErrorHandlerImpl
import com.desarrollodroide.data.repository.FileRepository
import com.desarrollodroide.data.repository.FileRepositoryImpl
import com.desarrollodroide.data.repository.SettingsRepository
import com.desarrollodroide.data.repository.SettingsRepositoryImpl
import com.desarrollodroide.data.repository.DisabledSyncWorks
import com.desarrollodroide.data.repository.LocalBookmarkLibrary
import com.desarrollodroide.data.repository.SyncWorks
import com.desarrollodroide.data.repository.SyncWorksImpl
import com.desarrollodroide.data.repository.SystemRepository
import com.desarrollodroide.data.repository.SystemRepositoryImpl
import com.desarrollodroide.data.repository.TagsRepository
import com.desarrollodroide.data.repository.TagsRepositoryImpl
import com.desarrollodroide.network.retrofit.FileRemoteDataSource
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.dsl.module

fun dataModule() = module {

    val preferencesDataStoreQualifier = named("preferencesDataStore")
    val protoDataStoreQualifier = named("protoDataStore")
    val protoRememberUserDataStoreQualifier = named("protoRememberUserDataStore")
    val protoHideTagDataStoreQualifier = named("protoHideTagDataStore")
    val protoSystemDataStoreQualifier = named("protoSystemDataStore")

    single(preferencesDataStoreQualifier) {
        PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler(
                produceNewData = { emptyPreferences() }
            ),
            produceFile = { androidContext().preferencesDataStoreFile("user_data") }
        )
    }

    single(protoDataStoreQualifier) {
        createProtoDataStore(UserPreferencesSerializer) { androidContext().preferencesDataStoreFile("objects_data") }
    }

    single(protoRememberUserDataStoreQualifier) {
        createProtoDataStore(RememberUserPreferencesSerializer) { androidContext().preferencesDataStoreFile("remember_user_data") }
    }

    single(protoHideTagDataStoreQualifier) {
        createProtoDataStore(HideTagSerializer) { androidContext().preferencesDataStoreFile("hide_tag_data") }
    }

    single(protoSystemDataStoreQualifier) {
        createProtoDataStore(SystemPreferencesSerializer) { androidContext().preferencesDataStoreFile("system_data") }
    }

    single { SettingsPreferencesDataSourceImpl(
        dataStore = get(preferencesDataStoreQualifier),
        protoDataStore = get(protoDataStoreQualifier),
        systemPreferences = get(protoSystemDataStoreQualifier),
        rememberUserProtoDataStore = get(protoRememberUserDataStoreQualifier),
        hideTagDataStore = get(protoHideTagDataStoreQualifier)
    ) as SettingsPreferenceDataSource }



    single { SettingsRepositoryImpl(
        settingsPreferenceDataSource = get()
    ) as SettingsRepository }

    single { BookmarksRepositoryImpl(
        apiService = lazy { get() },
        bookmarksDao = get(),
        tagDao = get(),
        bookmarkHtmlDao = get(),
        errorHandler = get(),
        syncWorks = get(),
    ) as BookmarksRepository }

    single { WorkManager.getInstance(get<Context>()) }
    single { ErrorHandlerImpl() as ErrorHandler }

    single {
        CrashHandlerImpl(
            settingsPreferenceDataSource = get()
        ) as CrashHandler
    }

}

fun standaloneDataModule() = module {
    single { WebsiteMetadataQueue(workManager = get()) }
    single { OfflineArticles(database = get(), work = get()) }
    single { LibraryBackup(database = get(), preferences = get(), cacheDir = androidContext().cacheDir) }
    single {
        LocalBookmarkLibrary(
            database = get(), errorHandler = get(), websiteQueue = get(),
            offlineArticles = get(), preferences = get(),
        )
    }
    single<TagsRepository> { get<LocalBookmarkLibrary>() }
    single<SyncWorks> { DisabledSyncWorks }
}

fun serverDataModule() = module {
    single<AuthRepository> {
        AuthRepositoryImpl(apiService = get(), settingsPreferenceDataSource = get(), errorHandler = get())
    }
    single<SystemRepository> {
        SystemRepositoryImpl(apiService = get(), settingsPreferenceDataSource = get(), errorHandler = get())
    }
    single { FileRemoteDataSource(client = get()) }
    single<FileRepository> {
        FileRepositoryImpl(context = androidContext(), remoteDataSource = lazy { get() })
    }
    single<TagsRepository> { TagsRepositoryImpl(apiService = get(), tagsDao = get(), errorHandler = get()) }
    single<SyncWorks> { SyncWorksImpl(workManager = get(), bookmarksDao = get()) }
}
