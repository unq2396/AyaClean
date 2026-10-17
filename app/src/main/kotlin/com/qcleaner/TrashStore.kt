package com.qcleaner

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/** Small durable store for the MVP. It deliberately stores only MediaStore ids/URIs. */
class TrashStore(context: Context) {
    private val prefs = context.getSharedPreferences("qcleaner_state", Context.MODE_PRIVATE)

    fun load(): Set<String> {
        val array = JSONArray(prefs.getString(KEY, "[]"))
        return buildSet { for (i in 0 until array.length()) add(array.getString(i)) }
    }

    /** Returns trash entries from newest added to oldest added. */
    fun loadNewestFirst(): List<String> {
        val timestamps = loadTimestamps()
        return load().sortedWith(
            compareByDescending<String> { timestamps[it] ?: 0L }
                .thenByDescending { it }
        )
    }

    fun save(uris: Set<String>) {
        val array = JSONArray()
        uris.forEach(array::put)
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    fun add(uri: Uri): Set<String> {
        val key = uri.toString()
        val entries = load().toMutableSet().also { it.add(key) }
        val timestamps = loadTimestamps().toMutableMap()
        // Re-adding an item means it has just entered the trash again.
        timestamps[key] = System.currentTimeMillis()
        saveTimestamps(timestamps)
        save(entries)
        return entries
    }

    fun remove(uri: Uri): Set<String> {
        val key = uri.toString()
        val entries = load().toMutableSet().also { it.remove(key) }
        val timestamps = loadTimestamps().toMutableMap().also { it.remove(key) }
        saveTimestamps(timestamps)
        save(entries)
        return entries
    }

    fun clear() {
        save(emptySet())
        saveTimestamps(emptyMap())
    }

    private fun loadTimestamps(): Map<String, Long> {
        val json = JSONObject(prefs.getString(TIMESTAMPS_KEY, "{}"))
        return buildMap {
            json.keys().forEach { key -> put(key, json.optLong(key, 0L)) }
        }
    }

    private fun saveTimestamps(timestamps: Map<String, Long>) {
        val json = JSONObject()
        timestamps.forEach { (uri, timestamp) -> json.put(uri, timestamp) }
        prefs.edit().putString(TIMESTAMPS_KEY, json.toString()).apply()
    }

    private companion object {
        const val KEY = "pending_delete_uris"
        const val TIMESTAMPS_KEY = "pending_delete_timestamps"
    }
}
