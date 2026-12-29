package com.desarrollodroide.pagekeeper.di

import android.content.Context
import com.desarrollodroide.pagekeeper.helpers.ThemeManager
import com.desarrollodroide.pagekeeper.helpers.ThemeManagerImpl
import org.koin.dsl.module

fun appModule() = module {
    single<ThemeManager> { ThemeManagerImpl(get()) }
    single { buildImageLoader(get<Context>()) }
}
