package com.nmp.droid.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class PlaylistSnapshot(
    val items: List<MediaEntry>,
    val index: Int,
    val positionMs: Long,
    val subtitleUri: String?
)

object PlaylistStore {
    private const val PREFS = "nmp_playlist"
    private const val KEY_ITEMS = "items"
    private const val KEY_INDEX = "index"
    private const val KEY_POSITION = "position_ms"
    private const val KEY_SUBTITLE = "subtitle_uri"

    fun load(context: Context): PlaylistSnapshot {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ITEMS, null) ?: return PlaylistSnapshot(emptyList(), 0, 0L, null)
        return try {
            val array = JSONArray(raw)
            val items = ArrayList<MediaEntry>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                items.add(
                    MediaEntry(
                        uri = obj.getString("uri"),
                        title = obj.optString("title", MediaEntry.titleFromUri(obj.getString("uri"))),
                        durationMs = obj.optLong("duration", 0L),
                        isVideo = obj.optBoolean("video", true)
                    )
                )
            }
            PlaylistSnapshot(
                items = items,
                index = prefs.getInt(KEY_INDEX, 0).coerceIn(0, (items.size - 1).coerceAtLeast(0)),
                positionMs = prefs.getLong(KEY_POSITION, 0L),
                subtitleUri = prefs.getString(KEY_SUBTITLE, null)
            )
        } catch (_: Exception) {
            PlaylistSnapshot(emptyList(), 0, 0L, null)
        }
    }

    fun save(
        context: Context,
        items: List<MediaEntry>,
        index: Int = 0,
        positionMs: Long = 0L,
        subtitleUri: String? = null
    ) {
        val array = JSONArray()
        for (item in items) {
            array.put(
                JSONObject()
                    .put("uri", item.uri)
                    .put("title", item.title)
                    .put("duration", item.durationMs)
                    .put("video", item.isVideo)
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ITEMS, array.toString())
            .putInt(KEY_INDEX, index)
            .putLong(KEY_POSITION, positionMs)
            .putString(KEY_SUBTITLE, subtitleUri)
            .apply()
    }

    fun saveSnapshot(context: Context, snapshot: PlaylistSnapshot) {
        save(context, snapshot.items, snapshot.index, snapshot.positionMs, snapshot.subtitleUri)
    }

    fun saveSubtitle(context: Context, subtitleUri: String?) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (subtitleUri == null) prefs.edit().remove(KEY_SUBTITLE).apply()
        else prefs.edit().putString(KEY_SUBTITLE, subtitleUri).apply()
    }
}
