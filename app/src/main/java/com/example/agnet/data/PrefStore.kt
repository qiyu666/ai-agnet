package com.example.agnet.data

import android.content.Context
import com.google.gson.Gson

/**
 * Tiny JSON-backed settings store.
 * Writes are debounced by the caller (ViewModel) to avoid I/O on every keystroke.
 */
class PrefStore(context: Context) {

    private val file = context.getFilesDir().resolve("settings.json")
    private val gson = Gson()

    @Volatile
    var settings: UserSettings = load()

    private fun load(): UserSettings {
        return if (file.exists()) {
            runCatching { gson.fromJson(file.readText(), UserSettings::class.java) }
                .getOrNull() ?: UserSettings()
        } else UserSettings()
    }

    fun save() {
        file.parentFile?.mkdirs()
        file.writeText(gson.toJson(settings))
    }
}
