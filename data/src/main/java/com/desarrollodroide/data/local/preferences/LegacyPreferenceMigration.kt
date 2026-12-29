package com.desarrollodroide.data.local.preferences

import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream

/** Reads the two old proto files once, without starting their old DataStores. */
internal class LegacyPreferenceMigration(
    private val systemFile: File,
    private val hiddenTagFile: File,
) : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences): Boolean = currentData[migrated] != true

    override suspend fun migrate(currentData: Preferences): Preferences {
        val system = readLegacyFields(systemFile)
        val hidden = readLegacyFields(hiddenTagFile)
        return currentData.toMutablePreferences().apply {
            fun <T> keepExisting(key: Preferences.Key<T>, value: T?) {
                if (this[key] == null && value != null) this[key] = value
            }
            keepExisting(PreferenceKeys.autoAddBookmark, system?.number(4)?.let { it != 0L })
            keepExisting(PreferenceKeys.compactView, system?.number(5)?.let { it != 0L })
            keepExisting(PreferenceKeys.selectedCategories, system?.strings(6)?.toSet())
            keepExisting(PreferenceKeys.lastCrashLog, system?.string(9))
            keepExisting(PreferenceKeys.useTwoPaneLayout, system?.number(10)?.let { it != 0L })
            val id = hidden?.number(1)?.toInt()
            val name = hidden?.string(2)
            if (id != null && id != 0 && !name.isNullOrBlank() && this[PreferenceKeys.hiddenTagId] == null) {
                this[PreferenceKeys.hiddenTagId] = id
                this[PreferenceKeys.hiddenTagName] = name
            }
            this[migrated] = true
        }.toPreferences()
    }

    override suspend fun cleanUp() = Unit

    private companion object {
        val migrated = booleanPreferencesKey("legacy_standalone_preferences_migrated")
    }
}

private data class LegacyFields(val numbers: Map<Int, Long>, val texts: Map<Int, List<String>>) {
    fun number(field: Int) = numbers[field]
    fun string(field: Int) = texts[field]?.lastOrNull()
    fun strings(field: Int) = texts[field].orEmpty()
}

private fun readLegacyFields(file: File): LegacyFields? {
    if (!file.isFile || file.length() > MAX_LEGACY_PREF_BYTES) return null
    return try {
        file.inputStream().buffered().use { input ->
            val numbers = mutableMapOf<Int, Long>()
            val texts = mutableMapOf<Int, MutableList<String>>()
            while (true) {
                val first = input.read()
                if (first < 0) break
                val tag = input.readVarint(first)
                val field = (tag ushr 3).toInt()
                if (field == 0) throw IOException("Invalid legacy preference field")
                when ((tag and 7).toInt()) {
                    0 -> numbers[field] = input.readVarint()
                    2 -> {
                        val length = input.readVarint()
                        if (length !in 0..MAX_LEGACY_PREF_BYTES) throw IOException("Invalid legacy preference length")
                        val bytes = ByteArray(length.toInt())
                        var offset = 0
                        while (offset < bytes.size) {
                            val count = input.read(bytes, offset, bytes.size - offset)
                            if (count < 0) throw EOFException()
                            offset += count
                        }
                        texts.getOrPut(field) { mutableListOf() } += bytes.decodeToString()
                    }
                    else -> throw IOException("Unknown legacy preference field type")
                }
            }
            LegacyFields(numbers, texts)
        }
    } catch (_: IOException) {
        null
    }
}

private fun InputStream.readVarint(first: Int = read()): Long {
    var byte = first
    var value = 0L
    for (shift in 0..63 step 7) {
        if (byte < 0) throw EOFException()
        if (shift == 63 && byte > 1) throw IOException("Invalid legacy preference integer")
        value = value or ((byte and 127).toLong() shl shift)
        if (byte and 128 == 0) return value
        byte = read()
    }
    throw IOException("Invalid legacy preference integer")
}

private const val MAX_LEGACY_PREF_BYTES = 1024L * 1024
