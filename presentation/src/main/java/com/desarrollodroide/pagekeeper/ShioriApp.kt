package com.desarrollodroide.pagekeeper

import android.app.Application
import android.util.Log
import com.desarrollodroide.data.backup.removeStaleBackupFiles
import com.desarrollodroide.data.helpers.CrashHandler
import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource
import com.desarrollodroide.data.local.room.dao.BookmarksDao
import com.desarrollodroide.data.website.BookmarkThumbnails
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.desarrollodroide.pagekeeper.di.presenterModule
import com.desarrollodroide.pagekeeper.di.appModule
import com.desarrollodroide.data.di.dataModule
import com.desarrollodroide.data.di.databaseModule
import org.koin.android.ext.android.inject
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class ShioriApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@ShioriApplication)
            modules(appModule(), presenterModule(), dataModule(), databaseModule())
        }
        val preferences: SettingsPreferenceDataSource by inject()
        CrashHandler.create(preferences)
        val thumbnails: BookmarkThumbnails by inject()
        val bookmarks: BookmarksDao by inject()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                removeStaleBackupFiles(cacheDir)
                thumbnails.removeOrphans(bookmarks)
                thumbnails.migrateLegacyImages(bookmarks)
            } catch (e: Exception) {
                Log.w("ShioriApplication", "Could not maintain local bookmark files", e)
            }
        }

    }
}

