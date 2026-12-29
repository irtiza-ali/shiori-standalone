package com.desarrollodroide.data.repository

import com.desarrollodroide.data.helpers.ThemeMode

interface SettingsRepository {
    suspend fun getAppearance(): Pair<ThemeMode, Boolean>
}
