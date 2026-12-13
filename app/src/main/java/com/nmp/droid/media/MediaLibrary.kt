package com.nmp.droid.media

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.nmp.droid.data.MediaEntry

object MediaLibrary {

    fun queryAll(context: Context): List<MediaEntry> {
        val result = ArrayList<MediaEntry>()
        result += queryCollection(
            context,
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
            video = true
        )
        result += queryCollection(
            context,
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
            video = false
        )
        result.sortBy { it.title.lowercase() }
        return result
    }

    private fun queryCollection(context: Context, collection: Uri, video: Boolean): List<MediaEntry> {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DURATION
        )
        val entries = ArrayList<MediaEntry>()
        context.contentResolver.query(collection, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val name = cursor.getString(nameCol) ?: continue
                val duration = if (durationCol >= 0) cursor.getLong(durationCol) else 0L
                entries.add(
                    MediaEntry(
                        uri = ContentUris.withAppendedId(collection, id).toString(),
                        title = name,
                        durationMs = duration,
                        isVideo = video
                    )
                )
            }
        }
        return entries
    }
}
