package com.desarrollodroide.data.repository

import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource

class SettingsRepositoryImpl(
    private val settingsPreferenceDataSource: SettingsPreferenceDataSource
): SettingsRepository {
    override suspend fun getAppearance() = settingsPreferenceDataSource.getAppearance()
}
