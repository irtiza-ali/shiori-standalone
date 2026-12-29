package com.desarrollodroide.data.local.preferences

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.preferencesOf
import com.desarrollodroide.data.helpers.ThemeMode
import com.desarrollodroide.model.Tag
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PreferenceMigrationTest {
    @Test
    fun `preserves legacy standalone settings and existing appearance`() = runTest {
        val folder = Files.createTempDirectory("legacy-shiori-preferences").toFile()
        try {
            val system = folder.resolve("system_data.preferences_pb").apply {
                writeBytes(byteArrayOf(32, 1, 40, 1, 50, 1, 55, 74, 1, 88, 80, 1))
            }
            val hidden = folder.resolve("hide_tag_data.preferences_pb").apply {
                writeBytes(byteArrayOf(8, 7, 18, 4) + "Read".encodeToByteArray())
            }
            val migration = LegacyPreferenceMigration(system, hidden)
            val original = preferencesOf(
                PreferenceKeys.theme to ThemeMode.DARK.name,
                PreferenceKeys.dynamicColors to true,
                PreferenceKeys.font to ReaderFontSize.SMALLER.name,
                PreferenceKeys.autoDownload to false,
            )
            val migrated = migration.migrate(original)
            assertFalse(migration.shouldMigrate(migrated))
            assertEquals(ThemeMode.DARK.name, migrated[PreferenceKeys.theme])
            assertEquals(true, migrated[PreferenceKeys.dynamicColors])
            assertEquals(ReaderFontSize.SMALLER.name, migrated[PreferenceKeys.font])
            assertEquals(false, migrated[PreferenceKeys.autoDownload])
            assertEquals(true, migrated[PreferenceKeys.autoAddBookmark])
            assertEquals(true, migrated[PreferenceKeys.compactView])
            assertEquals(true, migrated[PreferenceKeys.useTwoPaneLayout])
            assertEquals(setOf("7"), migrated[PreferenceKeys.selectedCategories])
            assertEquals(7, migrated[PreferenceKeys.hiddenTagId])
            assertEquals("Read", migrated[PreferenceKeys.hiddenTagName])
            assertEquals("X", migrated[PreferenceKeys.lastCrashLog])
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun `a damaged legacy store is ignored and tag deletion clears both preferences`() = runTest {
        val folder = Files.createTempDirectory("damaged-shiori-preferences").toFile()
        try {
            val system = folder.resolve("system_data.preferences_pb").apply { writeBytes(byteArrayOf(50, 10, 55)) }
            val hidden = folder.resolve("hide_tag_data.preferences_pb").apply {
                writeBytes(byteArrayOf(8, 7, 18, 4) + "Read".encodeToByteArray())
            }
            val preferences = SettingsPreferencesDataSourceImpl(PreferenceDataStoreFactory.create(
                migrations = listOf(LegacyPreferenceMigration(system, hidden)),
                scope = backgroundScope,
                produceFile = { folder.resolve("user_data.preferences_pb") },
            ))
            assertTrue(preferences.autoDownloadArticlesFlow.first())
            assertFalse(preferences.autoAddBookmarkFlow.first())
            assertEquals(7, preferences.hideTagFlow.first()?.id)
            preferences.setSelectedCategories(listOf("7", "8"))
            preferences.addSelectedCategory(Tag(id = 8, name = "Keep"))
            preferences.removeDeletedTag(7)
            assertEquals(listOf("8"), preferences.selectedCategoriesFlow.first())
            assertEquals(null, preferences.hideTagFlow.first())
        } finally {
            folder.deleteRecursively()
        }
    }
}
