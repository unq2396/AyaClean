package com.qcleaner

import android.content.Context
import android.net.Uri
import org.json.JSONArray

/** Small durable store for the MVP. It deliberately stores only MediaStore ids/URIs. */
class TrashStore(context: Context) {
    private val prefs = context.getSharedPreferences("qcleaner_state", Context.MODE_PRIVATE)

    fun load(): Set<String> {
        val array = JSONArray(prefs.getString(KEY, "[]"))
        return buildSet { for (i in 0 until array.length()) add(array.getString(i)) }
    }

    fun save(uris: Set<String>) {
        val array = JSONArray()
        uris.forEach(array::put)
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    fun add(uri: Uri): Set<String> = load().toMutableSet().also { it.add(uri.toString()); save(it) }
    fun remove(uri: Uri): Set<String> = load().toMutableSet().also { it.remove(uri.toString()); save(it) }
    fun clear() = save(emptySet())

    private companion object { const val KEY = "pending_delete_uris" }
}
