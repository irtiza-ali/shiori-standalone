package com.desarrollodroide.pagekeeper.helpers

import android.util.Log
import androidx.compose.runtime.mutableStateOf
import com.desarrollodroide.data.helpers.ThemeMode
import com.desarrollodroide.data.repository.SettingsRepository
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ThemeManagerImpl(settingsRepository: SettingsRepository) : ThemeManager {
    override var themeMode = mutableStateOf(ThemeMode.AUTO)
    override var useDynamicColors = mutableStateOf(false)

    init {
        // Draw the first frame with the system theme while the process reads DataStore.
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                val (mode, dynamicColors) = withContext(Dispatchers.IO) {
                    settingsRepository.getThemeMode() to settingsRepository.getUseDynamicColors()
                }
                themeMode.value = mode
                useDynamicColors.value = dynamicColors
            } catch (e: IOException) {
                Log.w("ThemeManager", "Could not load appearance preferences", e)
            }
        }
    }
}
