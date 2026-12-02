package com.shanshi.androidmemeclassifier

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Folder(val uri: String, val name: String)

class FolderStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadFolders(): List<Folder> {
        val raw = prefs.getString(KEY_FOLDERS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map { index ->
                val obj = array.getJSONObject(index)
                Folder(obj.getString("uri"), obj.getString("name"))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveFolders(folders: List<Folder>) {
        val array = JSONArray()
        folders.forEach { folder ->
            array.put(JSONObject().put("uri", folder.uri).put("name", folder.name))
        }
        prefs.edit().putString(KEY_FOLDERS, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "meme_folders"
        private const val KEY_FOLDERS = "folders"
    }
}
